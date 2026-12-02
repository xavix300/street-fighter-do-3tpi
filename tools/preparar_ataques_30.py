"""Expande os originais HD corrigidos para os dois packs de recursos.

python tools/preparar_ataques_30.py PASTA_ORIGINAIS PASTA_DESTINO
Dependências de preparação: numpy, Pillow e opencv-python-headless (4.12).
Os manifestos da origem definem as fases. A origem deve ser uma árvore de
poses-chave separada das pastas fighter_02 e fighter_02_hd de destino.
"""

import argparse
from pathlib import Path
import shutil
from tempfile import TemporaryDirectory

import cv2
import numpy as np
from PIL import Image


NORMALS = ("lp", "mp", "hp", "lk", "mk", "hk")
ATTACKS = (NORMALS + tuple("crouch_" + k for k in NORMALS)
           + tuple("air_" + k for k in NORMALS)
           + ("anti_air_mp", "anti_air_crouch_mp", "collarbone_breaker",
              "solar_plexus", "short_uppercut", "axe_kick", "whirlwind_kick"))
PHASES = ("preparacao", "ativos", "recuperacao")
COUNT = 30
SIZE = (512, 448)
BASELINE = 432


def distribute(counts):
    # Método dos maiores restos: soma exata, inclusive com fases assimétricas.
    total = sum(counts)
    lengths = [n * COUNT // total for n in counts]
    order = sorted(range(3), key=lambda i: -(counts[i] * COUNT % total))
    for index in order[:COUNT - sum(lengths)]:
        lengths[index] += 1
    return lengths


def remap(image, points):
    return cv2.remap(image, points, None, cv2.INTER_LINEAR,
                     borderMode=cv2.BORDER_CONSTANT)


def inverse_map(grid, forward, t):
    # O fluxo está definido na pose de origem. Inverter a deformação no
    # ponto de destino evita abrir buracos em áreas que se deslocam.
    points = grid - t * forward
    for _ in range(3):
        points = grid - t * remap(forward, points)
    return points


def motion_inputs(image):
    rgba = np.asarray(image, dtype=np.float32)
    alpha = rgba[:, :, 3:4] / 255
    rgba[:, :, :3] *= alpha
    gray = cv2.cvtColor(rgba[:, :, :3] + (1 - alpha) * 32, cv2.COLOR_RGB2GRAY)
    return rgba, gray.astype(np.uint8)


def coherent_flow(flow, reverse, alpha, grid):
    # Onde não há correspondência nos dois sentidos, emprestar o deslocamento
    # do tecido vizinho. Suavizar antes da deformação evita rasgar a silhueta.
    disagreement = np.linalg.norm(flow + remap(reverse, grid + flow), axis=2)
    weight = (alpha / 255) / (1 + (disagreement / 3) ** 2)
    numerator = cv2.GaussianBlur(flow * weight[:, :, None], (0, 0), 9)
    denominator = cv2.GaussianBlur(weight, (0, 0), 9)
    field = numerator / (denominator[:, :, None] + 0.02)
    # Um limite no gradiente evita dobras da malha nas fronteiras mão/fundo.
    steepness = max(float(np.abs(np.diff(field, axis=axis)).max()) for axis in (0, 1))
    return field * min(1, 0.8 / max(steepness, 0.01))


def inbetweens(a, b, divisions, *, baseline=BASELINE):
    if divisions == 1:
        return
    rgba_a, gray_a = motion_inputs(a)
    rgba_b, gray_b = motion_inputs(b)
    estimator = cv2.DISOpticalFlow_create(cv2.DISOPTICAL_FLOW_PRESET_MEDIUM)
    flow_a = estimator.calc(gray_a, gray_b, None)
    flow_b = estimator.calc(gray_b, gray_a, None)
    grid = np.stack(np.meshgrid(np.arange(a.width), np.arange(a.height)),
                    axis=-1).astype(np.float32)
    flow_a, flow_b = (coherent_flow(flow_a, flow_b, rgba_a[:, :, 3], grid),
                      coherent_flow(flow_b, flow_a, rgba_b[:, :, 3], grid))
    for index in range(1, divisions):
        t = index / divisions
        pa = inverse_map(grid, flow_a, t)
        pb = inverse_map(grid, flow_b, 1 - t)
        warped_a, warped_b = remap(rgba_a, pa), remap(rgba_b, pb)
        # Numa oclusão ou numa rotação brusca, misturar duas pernas produz
        # fantasmas. Conservar nesses pixels o contorno da pose mais próxima.
        nearest = warped_a if t <= 0.5 else warped_b
        difference = np.abs(warped_a - warped_b)
        agreement = np.clip(1 - difference.max(axis=2, keepdims=True) / 48, 0, 1)
        mixed = nearest + agreement * ((1 - t) * warped_a + t * warped_b - nearest)
        alpha = mixed[:, :, 3:4]
        mixed[:, :, :3] *= 255 / np.maximum(1, alpha)
        mixed[alpha[:, :, 0] < 2] = 0
        pose = Image.fromarray(mixed.round().clip(0, 255).astype(np.uint8))
        box = pose.getbbox()
        if box is None:
            raise ValueError("Pose interpolada vazia")
        if baseline is None:
            yield pose
            continue
        canvas = Image.new("RGBA", a.size)
        canvas.paste(pose, (0, baseline - box[3]))
        yield canvas


def prepare(source, stage, action):
    folder = source / action
    data = dict(line.strip().split("=", 1) for line in
                (folder / "animacao.properties").read_text(encoding="utf-8").splitlines()
                if "=" in line and not line.startswith("#"))
    counts = [int(data[key]) for key in PHASES]
    if not (all(n >= 2 for n in counts) and sum(counts) == int(data["poses"]) < COUNT):
        raise ValueError(f"{folder}: é necessário um original com três fases e menos de 30 poses")
    targets = distribute(counts)
    hd, sd = (stage / pack / action for pack in ("fighter_02_hd", "fighter_02"))
    hd.mkdir(parents=True)
    sd.mkdir(parents=True)
    index_out = 0

    def save(pose, original=None):
        nonlocal index_out
        if pose.size != SIZE or pose.mode != "RGBA" or not pose.getbbox():
            raise ValueError(f"Pose HD inválida em {action}")
        index_out += 1
        filename = f"{action}_{index_out:03}.png"
        if original:
            shutil.copyfile(original, hd / filename)
        else:
            pose.save(hd / filename)
        small = pose.resize((128, 112), Image.Resampling.LANCZOS)
        small.paste((0, 0, 0, 0), (0, 108, 128, 112))
        small.save(sd / filename)

    offset = 0
    for phase, (count, target) in enumerate(zip(counts, targets)):
        # A primeira pose ativa continua a marcar o contacto. Também há
        # transições entre o último desenho da preparação e o primeiro ativo.
        # A última pose ativa é desenhada antes de passar à recuperação.
        intervals = count if phase == 0 else count - 1
        target_intervals = target if phase == 0 else target - 1
        for i in range(count):
            path = folder / f"{action}_{offset+i+1:03}.png"
            with Image.open(path) as raw:
                current = raw.convert("RGBA")
            save(current, path)
            if i < intervals:
                next_path = folder / f"{action}_{offset+i+2:03}.png"
                with Image.open(next_path) as raw:
                    following = raw.convert("RGBA")
                divisions = round((i+1) * target_intervals / intervals) - round(i * target_intervals / intervals)
                for pose in inbetweens(current, following, divisions):
                    save(pose)
        offset += count

    assert index_out == COUNT
    data.update(dict(zip(PHASES, map(str, targets))))
    data["poses"] = str(COUNT)
    manifest = "".join(f"{key}={value}\n" for key, value in data.items())
    for output in (hd, sd):
        (output / "animacao.properties").write_text(manifest, encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("originais", type=Path)
    parser.add_argument("destino", type=Path)
    parser.add_argument("--acoes", nargs="+", choices=ATTACKS, default=ATTACKS)
    args = parser.parse_args()
    source, dest = args.originais.resolve(), args.destino.resolve()
    if source in (dest / "fighter_02", dest / "fighter_02_hd"):
        parser.error("Escolha uma pasta de originais independente do destino")
    cv2.setNumThreads(2)
    with TemporaryDirectory(prefix="fighter02-30-") as tmp:
        stage = Path(tmp)
        for action in args.acoes:
            prepare(source, stage, action)
            print(f"{action}: {COUNT}", flush=True)
        shutil.copytree(stage, dest, dirs_exist_ok=True)


if __name__ == "__main__":
    main()
