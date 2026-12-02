"""Ajusta as caixas de combate às silhuetas dos atlas HD."""

import argparse
import csv
from collections import defaultdict
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

from compilar_animacoes_hd import COLUMNS, COUNT, PACK_NAMES, PACKS

# Ponto de contacto no primeiro fotograma ativo, medido em unidades do jogo.
# Nos golpes com dois contactos, cada janela tem a sua própria referência.
CONTACTS = {
    "lp": ([(76, 30)], [(60, 36)], [(72, 23)], (14, 10)),
    "mp": ([(78, 32)], [(71, 44)], [(77, 28)], (16, 12)),
    "hp": ([(78, 41)], [(60, 18)], [(73, 29)], (19, 13)),
    "lk": ([(65, 102)], [(65, 45)], [(60, 87)], (16, 12)),
    "mk": ([(77, 87)], [(72, 55)], [(65, 37)], (20, 13)),
    "hk": ([(78, 51)], [(75, 43)], [(53, 17)], (22, 14)),
    "crouch_lp": ([(68, 67)], [(58, 58)], [(57, 61)], (14, 10)),
    "crouch_mp": ([(73, 64)], [(55, 58)], [(69, 58)], (16, 12)),
    "crouch_hp": ([(65, 71)], [(50, 18)], [(55, 27)], (15, 18)),
    "crouch_lk": ([(83, 80)], [(71, 99)], [(45, 97)], (16, 11)),
    "crouch_mk": ([(77, 83)], [(58, 79)], [(60, 70)], (20, 12)),
    "crouch_hk": ([(79, 80)], [(58, 92)], [(80, 95)], (22, 12)),
    "anti_air_mp": ([(51, 27)], [(54, 26)], [(26, 13)], (14, 16)),
    "anti_air_crouch_mp": ([(59, 20)], [(54, 33)], [(34, 42)], (14, 16)),
    "air_lp": ([(77, 41)], [(52, 39)], [(68, 48)], (14, 11)),
    "air_mp": ([(73, 53)], [(58, 48)], [(45, 57)], (15, 13)),
    "air_hp": ([(65, 65)], [(64, 45)], [(80, 41)], (18, 14)),
    "air_lk": ([(73, 64)], [(59, 85)], [(70, 50)], (16, 12)),
    "air_mk": ([(79, 86)], [(63, 96)], [(84, 55)], (20, 13)),
    "air_hk": ([(82, 57)], [(76, 60)], [(86, 60)], (22, 13)),
    "collarbone_breaker": ([(78, 59)], [(74, 31)], [(59, 60)], (16, 16)),
    "solar_plexus": ([(88, 31)], [(66, 70)], [(79, 30)], (17, 16)),
    "short_uppercut": ([(64, 10)], [(51, 36)], [(53, 10)], (15, 18)),
    "axe_kick": ([(65, 25), (73, 76)], [(72, 47), (67, 45)],
                 [(38, 15), (70, 59)], (21, 15)),
    "whirlwind_kick": ([(78, 44)], [(62, 86)], [(80, 42)], (22, 14)),
}

# Primeiro tick ativo e recuperação após o último tick ativo, em passos de 60 Hz.
# A recuperação dos ataques aéreos é controlada pela aterragem.
RITMO = {
    "lk": (10, 10),
    "crouch_lk": (10, 9),
    "air_lk": (10, None),
    "hp": (17, 24),
    "hk": (18, 22),
    "crouch_hp": (15, 20),
    "crouch_hk": (17, 23),
    "air_hp": (15, None),
    "air_hk": (17, None),
}


def alongar_fase(duracoes, inicio, fim, extra):
    # Distribui os ticks extra sem saltar poses nem deslocar os índices do atlas.
    quantidade = fim - inicio
    for i in range(quantidade):
        duracoes[inicio + i] += (i + 1) * extra // quantidade - i * extra // quantidade


def ritmo_de_ataque(acao, poses):
    duracoes = [ticks for ticks, _ in poses]
    if acao not in RITMO:
        return duracoes, 0
    arranque, recuperacao = RITMO[acao]
    ativas = [i for i, (_, caixas) in enumerate(poses) if any(caixa[0] == "HIT" for caixa in caixas)]
    primeira, fim = ativas[0], ativas[-1] + 1
    alongar_fase(duracoes, 0, primeira, arranque - 1 - sum(duracoes[:primeira]))
    extra = 0 if recuperacao is None else recuperacao - sum(duracoes[fim:])
    alongar_fase(duracoes, fim, len(poses), extra)
    if min(duracoes) < 1:
        raise ValueError(f"Ritmo sem tempo para todas as poses: {acao}")
    return duracoes, extra


def read_frames(pack):
    actions = defaultdict(dict)
    with (pack / "combate.csv").open(encoding="utf-8", newline="") as stream:
        for action, pose, ticks, *box in csv.reader(
                (line for line in stream if not line.startswith("#") and line.strip()), delimiter=";"):
            actions[action.lower()].setdefault(int(pose) - 1, (int(ticks), []))[1].append(box)
    return {action: [poses[i] for i in range(len(poses))] for action, poses in actions.items()}


def read_layout(directory):
    return {action: tuple(map(int, values)) for action, *values in (
        line.split(";") for line in (directory / "atlas.csv").read_text(encoding="utf-8").splitlines()
        if line and not line.startswith("#")
    )}


def pose_mask(atlas, layout, slot):
    canvas = extrair_pose(atlas, layout, slot)
    return np.asarray(canvas.resize((128, 112), Image.Resampling.BOX)) >= 100


def extrair_pose(atlas, layout, slot):
    x, y, width, height, *formato = layout
    densidade = formato[1] if formato else 4
    w, h = width * densidade // 4, height * densidade // 4
    left, top = slot % COLUMNS * w, slot // COLUMNS * h
    pose = atlas.crop((left, top, left + w, top + h))
    if (w, h) != (width, height):
        pose = pose.resize((width, height), Image.Resampling.BILINEAR)
    canvas = Image.new(atlas.mode, (512, 448))
    canvas.paste(pose, (x, y))
    return canvas


def hurtboxes(mask):
    top, bottom = np.flatnonzero(mask.any(axis=1))[[0, -1]]
    bands = np.rint(np.linspace(top, bottom + 1, 7)).astype(int)
    identifier = 1
    for start, end in zip(bands, bands[1:]):
        band = mask[start:end]
        columns = np.flatnonzero(band.any(axis=0))
        # Separa braços e pernas quando há um intervalo visível entre eles.
        for part in np.split(columns, np.flatnonzero(np.diff(columns) > 4) + 1):
            if part.size < 2:
                continue
            left, right = int(part[0]), int(part[-1]) + 1
            rows = np.flatnonzero(band[:, left:right].any(axis=1))
            y = start + rows[0]
            yield "HURT", f"silhueta-{identifier}", left - 33, y - 1, right - left + 2, rows[-1] - rows[0] + 3, 0, 0, 0
            identifier += 1


def snap_contact(mask, point):
    ys, xs = np.nonzero(mask)
    distances = (xs - 32 - point[0]) ** 2 + (ys - point[1]) ** 2
    nearest = int(np.argmin(distances))
    return int(xs[nearest]) - 32, int(ys[nearest])


def box_for_contact(mask, previous, point):
    x, y = point
    if previous is not None:
        old_mask, old_point = previous
        marker = np.array([[[old_point[0] + 32, old_point[1]]]], dtype=np.float32)
        found, status, _ = cv2.calcOpticalFlowPyrLK(
            old_mask.astype("uint8") * 255, mask.astype("uint8") * 255, marker, None,
            winSize=(15, 15), maxLevel=2)
        if status[0, 0]:
            match_x, match_y = np.rint(found[0, 0]).astype(int)
            if np.hypot(match_x - 32 - x, match_y - y) <= 16:
                x, y = match_x - 32, match_y
    return snap_contact(mask, (x, y))


def pushboxes(source, reference, index):
    if source is reference:
        return [box for box in source[index][1] if box[0] == "PUSH"]
    own_active = [i for i, (_, boxes) in enumerate(source) if any(b[0] == "HIT" for b in boxes)]
    shared_active = [i for i, (_, boxes) in enumerate(reference) if any(b[0] == "HIT" for b in boxes)]
    boundaries = (0, shared_active[0], shared_active[-1] + 1, len(reference))
    durations = np.cumsum([0, *(ticks for ticks, _ in reference)])
    own = (0, own_active[0], own_active[-1] + 1, len(source))
    for phase, (start, end) in enumerate(zip(boundaries, boundaries[1:])):
        if start <= index < end:
            fraction = (durations[index] - durations[start]) / (durations[end] - durations[start])
            pose = own[phase] + int(fraction * (own[phase + 1] - own[phase]))
            return [box for box in source[pose][1] if box[0] == "PUSH"]
    raise ValueError(index)


def fit_pack(pack, reference, destination, adjusted):
    installed = PACKS / "poses-diretas" / pack.name
    layouts = read_layout(installed)
    overrides = read_layout(adjusted) if adjusted and (adjusted / "atlas.csv").exists() else {}
    if any(len(layout) != 4 for layout in (layouts | overrides).values()):
        raise ValueError("Usa afinar_normais_hd.py para gerar os atlas e as caixas a um frame por tick.")
    source = reference if pack.name == "sintra" else read_frames(pack)
    fighter = PACK_NAMES.index(pack.name)
    destination.mkdir(parents=True, exist_ok=True)
    output = destination / "combate-hd.csv"
    with output.open("w", encoding="utf-8", newline="") as stream:
        stream.write("# acao;pose;ticks;tipo;id;x;y;largura;altura;dano;hitStun;blockStun\n")
        writer = csv.writer(stream, delimiter=";", lineterminator="\n")
        for action, own in source.items():
            visual = reference[action] if action in CONTACTS else own
            durations, extra_recovery = ritmo_de_ataque(action, visual)
            directory = adjusted if action in overrides else installed
            layout = overrides[action] if action in overrides else layouts[action]
            with Image.open(directory / f"{action}.png") as image:
                atlas = image.getchannel("A")
            last_contact = None
            window = -1
            for i, (_, boxes) in enumerate(visual):
                ticks = durations[i]
                # O atlas usa o mesmo índice lógico e a mesma divisão de 60 amostras que a vista.
                mask = pose_mask(atlas, layout, i * COUNT // len(visual))
                fitted = [*hurtboxes(mask), *pushboxes(own, visual, i)]
                hits = [box for box in boxes if box[0] == "HIT"]
                if hits:
                    if last_contact is None:
                        window += 1
                    contact = CONTACTS[action]
                    point = box_for_contact(mask, last_contact, contact[fighter][window])
                    last_contact = mask, point
                    x, y = point
                    width, height = contact[-1]
                    for hit in hits:
                        damage, hit_stun, block_stun = map(int, hit[-3:])
                        # A recuperação extra mantém a vantagem no acerto limpo e aumenta o risco na guarda.
                        fitted.append([*hit[:2], x - width // 2, y - height // 2, width, height,
                                       damage, hit_stun + extra_recovery, block_stun])
                else:
                    last_contact = None
                if pack.name == "sintra" and action == "crouch":
                    ticks = 1
                writer.writerows((action.upper(), i + 1, ticks, *box) for box in fitted)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destino", type=Path)
    parser.add_argument("--atlas-ajustado", type=Path)
    args = parser.parse_args()
    reference = read_frames(PACKS / "sintra")
    for name in PACK_NAMES:
        adjusted = args.atlas_ajustado / name if args.atlas_ajustado else None
        fit_pack(PACKS / name, reference, args.destino / name, adjusted)
