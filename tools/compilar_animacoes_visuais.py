"""Empacota apenas poses de origem, com retenção da pose entre capturas.

Requer Pillow, NumPy e OpenCV. Por omissão só escreve na pasta de destino
indicada. O CSV de combate e as suas poses de referência continuam intactos.
"""

import argparse
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
PACKS = ROOT / "src/main/resources/assets/textures/fighters"
POSES = ROOT / "assets/sintra-poses"
SIZE = (256, 224)
COUNT = 60
COLS = 10
CYCLIC = {"idle", "stance", "guard", "walk_forward", "walk_backward"}
PACK_NAMES = ("fighter_01_hd", "fighter_02_hd", "sintra")


def sprite(path):
    with Image.open(path) as image:
        return np.asarray(image.convert("RGBA").resize(SIZE, Image.Resampling.LANCZOS)).copy()


def silhouette(rgba):
    """Retém o recorte principal e elimina píxeis isolados e névoa residual."""
    alpha = rgba[..., 3]
    count, labels, stats, _ = cv2.connectedComponentsWithStats((alpha >= 40).astype("uint8"))
    if count < 2:
        raise ValueError("Pose sem silhueta utilizável")
    size = stats[1:, cv2.CC_STAT_AREA]
    body = np.flatnonzero(size >= size.max() * .014) + 1
    margin = cv2.dilate(np.isin(labels, body).astype("uint8"), np.ones((3, 3), "uint8"))
    alpha[margin == 0] = 0
    rgba[alpha == 0, :3] = 0
    return rgba


def bounds(frame):
    box = Image.fromarray(frame[..., 3]).getbbox()
    if not box:
        raise ValueError("Pose vazia")
    return box


def read_actions(pack):
    actions = defaultdict(dict)
    for row in (pack / "combate.csv").read_text(encoding="utf-8-sig").splitlines():
        if not row.strip() or row.startswith("#"):
            continue
        action, pose, _, box, _, x, y, w, h, *_ = row.split(";")
        i = int(pose) - 1
        hits = actions[action.lower()].setdefault(i, [])
        if box == "HIT":
            x, y, w, h = map(int, (x, y, w, h))
            hits.append(((x + 32) * 2, y * 2, w * 2, h * 2))
    return {action: [frames[i] for i in range(len(frames))] for action, frames in actions.items()}


def read_sheet(directory, name, cols=4, rows=3):
    path = directory / (name + ".png")
    if not path.exists():
        return []
    with Image.open(path) as source:
        source = np.asarray(source.convert("RGBA"))
    h, w = source.shape[:2]
    alpha = source[..., 3]
    # Cada pessoa é uma componente opaca. As margens da grelha são aproximadas.
    _, labels, stats, centers = cv2.connectedComponentsWithStats((alpha >= 185).astype("uint8"))
    selected = {}
    for i, (x, y) in enumerate(centers[1:], 1):
        cell = (min(rows - 1, int(y * rows / h)), min(cols - 1, int(x * cols / w)))
        if cell not in selected or stats[i, cv2.CC_STAT_AREA] > stats[selected[cell], cv2.CC_STAT_AREA]:
            selected[cell] = i
    keys = []
    for row in range(rows):
        for col in range(cols):
            i = selected.get((row, col))
            if i is None or stats[i, cv2.CC_STAT_AREA] < 3500:
                raise ValueError(f"{path.name}: célula {row+1}/{col+1} sem corpo completo")
            x, y, width, height, _ = stats[i]
            if min(x, y, w - x - width, h - y - height) < 2:
                raise ValueError(f"{path.name}: pose {len(keys)+1} cortada pela margem da imagem")
            ys, xs = slice(y-2, y+height+2), slice(x-2, x+width+2)
            tile = source[ys, xs].copy()
            body = (labels[ys, xs] == i).astype("uint8")
            margin = cv2.dilate(body, np.ones((3, 3), "uint8"))
            a = np.clip((tile[..., 3].astype(np.float32) - 105) * (255 / 141), 0, 255)
            tile[..., 3] = (a * margin).astype("uint8")
            tile[tile[..., 3] == 0, :3] = 0
            left, top, right, bottom = bounds(tile)
            keys.append(tile[top:bottom, left:right])
    return keys


def align(key, reference, hit=None, airborne=False):
    """Regista o novo corpo na silhueta esperada pelas caixas existentes."""
    left, top, right, bottom = bounds(reference)
    h = bottom - top
    kh, kw = key.shape[:2]
    scale = min(h / kh, (SIZE[0] - 8) / kw)
    width, h = round(kw * scale), round(kh * scale)
    top = bottom - h
    if hit:
        x = right - width
        hx, hy, hw, hh = hit
        hand_y, hand_x = np.nonzero(key[..., 3] > 192)
        tip = hand_x >= np.quantile(hand_x, .975)
        tip_y = np.median(hand_y[tip]) / kh
        target_y = hy + hh / 2
        # Corrige a altura do contacto conservando o apoio do pé nos golpes no chão.
        if airborne:
            top = round(np.clip(target_y - h * tip_y, max(3, top - 28), min(SIZE[1] - h - 3, top + 28)))
        tip_x = np.median(hand_x[tip]) * width / kw
        x = round(np.clip(hx + hw * .72 - tip_x, x - 14, x + 14))
    else:
        # O centro do torso resiste melhor a mudanças na extensão dos braços.
        section = key[kh*29//100:kh*56//100, :, 3]
        target = reference[top+h*29//100:top+h*56//100, :, 3]
        _, body_x = np.nonzero(section > 128)
        _, target_x = np.nonzero(target > 128)
        x = round(np.median(target_x) - np.median(body_x) * width / kw)
    x = max(4, min(SIZE[0] - width - 4, x))
    frame = Image.new("RGBA", SIZE)
    frame.paste(Image.fromarray(key).resize((width, h), Image.Resampling.LANCZOS), (x, top))
    return np.asarray(frame)


def sintra_keys(sheets):
    """Cada entrada indica as poses únicas de um movimento e o ponto de impacto."""
    idle = sheets["idle"]
    if not idle:
        return {}
    ready = idle[0]
    result = {"idle": (idle, None), "stance": (idle, None)}
    if m := sheets["mov"]:
        result.update(walk_forward=(m[:4], None), walk_backward=(m[4:8], None),
                      jump=(m[8:], None), jump_side=(m[8:], None))
    for family, names in (("punch", ("lp", "mp", "hp")), ("kick", ("lk", "mk", "hk")),
                          ("special", ("collarbone_breaker", "solar_plexus", "short_uppercut"))):
        if m := sheets[family]:
            for i, name in enumerate(names):
                result[name] = ([ready, *m[i*4:i*4+4], ready], 3)
    if m := sheets["crouch"]:
        low = m[3]
        result.update(crouch=([ready, m[0], m[1], low], None), low_block=([low, m[2]], None),
                      crouch_lp=([low, m[4], m[5], low], 2),
                      crouch_mp=([low, m[4], m[6], m[5], low], 2),
                      crouch_hp=([low, m[4], m[7], m[6], low], 2),
                      anti_air_crouch_mp=([low, m[4], m[7], m[5], low], 2),
                      crouch_lk=([low, m[8], m[10], m[11], low], 2),
                      crouch_mk=([low, m[9], m[10], m[11], low], 2),
                      crouch_hk=([low, m[8], m[9], m[10], m[11], low], 3))
    if m := sheets["air"]:
        mid = m[0]
        result.update(air_lp=([mid, m[1], mid], 1), air_mp=([mid, m[1], m[2], m[3], mid], 2),
                      air_hp=([mid, m[2], m[3], mid], 1), air_lk=([mid, m[4], m[5], m[7], mid], 2),
                      air_mk=([mid, m[4], m[6], m[7], mid], 2),
                      air_hk=([mid, m[9], m[10], m[11], mid], 2),
                      whirlwind_kick=([ready, m[8], m[9], m[10], m[11], ready], 3))
    if m := sheets["special"]:
        result["anti_air_mp"] = ([ready, m[8], m[10], m[11], ready], 2)
    if m := sheets["kick"]:
        result["axe_kick"] = ([ready, m[9], m[10], m[6], m[11], ready], 2)
    if m := sheets["reaction"]:
        result.update(guard=([ready, m[0], m[1]], None), block=([m[0], m[1], m[0]], None),
                      hit=([ready, m[2], m[3]], None), knockout=(m[4:8], None),
                      taunt=([ready, m[8], m[9], m[11], ready], None),
                      victory=([ready, m[8], m[9], m[11]], None),
                      celebration=([ready, m[8], m[9], m[10], m[11]], None))
    return result


def pose_slots(count):
    return [i * COUNT // count for i in range(count + 1)]


def queda(key, scale):
    height, width = key.shape[:2]
    scale = min(scale, (SIZE[0] - 8) / width, 205 / height)
    w, h = round(width * scale), round(height * scale)
    frame = Image.new("RGBA", SIZE)
    frame.paste(Image.fromarray(key).resize((w, h), Image.Resampling.LANCZOS),
                ((SIZE[0] - w) // 2, 216 - h))
    return np.asarray(frame)


def prepare_keys(name, original, active, replacement):
    n = len(original)
    cyclic = name in CYCLIC
    slots = pose_slots(n)
    keys, impact = replacement
    end = COUNT if cyclic else COUNT - 1
    if len(keys) == 1:
        points = [0]
    elif impact is None:
        points = [round(i * end / (len(keys) if cyclic else len(keys)-1)) for i in range(len(keys))]
    else:
        first_hit = next(i for i, boxes in enumerate(active) if boxes)
        contact = slots[first_hit]
        contact = int(np.clip(contact, impact, end - len(keys) + impact + 1))
        points = [round(i * contact / impact) if i <= impact
                  else contact + round((i - impact) * (end - contact) / (len(keys)-1-impact))
                  for i in range(len(keys))]
    output = []
    for i, (slot, key) in enumerate(zip(points, keys)):
        look = int(np.clip(np.searchsorted(slots, slot, side="right") - 1, 0, n - 1))
        hit = active[first_hit][0] if i == impact else None
        pose = (queda(key, 187 / keys[0].shape[0]) if name == "knockout" and n == 1
                else align(key, original[look], hit=hit, airborne=name.startswith("air_")))
        output.append((slot, pose))
    return output


def carregar_poses(folder):
    poses = [silhouette(sprite(path)) for path in sorted(folder.glob("*.png"))]
    if not poses:
        raise ValueError(f"Faltam poses de origem em {folder}")
    return poses


def manter(poses, quantidade):
    if not poses:
        raise ValueError("Fase sem poses de origem")
    if quantidade == 0:
        return []
    return [poses[min(len(poses)-1, i * len(poses) // quantidade)] for i in range(quantidade)]


def fotos_f1(name, active, capturas):
    if name in capturas and (not any(active) or len(capturas[name]) > 1):
        poses = capturas[name]
    elif name == "jump_side":
        poses = capturas["jump"]
    elif name == "crouch":
        poses = [capturas["idle"][0], capturas["low_block"][0]]
    else:
        # Sem a tomada específica, usar fotografias do próprio lutador como provisório.
        base = {"anti_air_mp": "hp", "anti_air_crouch_mp": "hp", "collarbone_breaker": "mp",
                "solar_plexus": "hp", "short_uppercut": "hp", "axe_kick": "hk",
                "whirlwind_kick": "mk"}.get(name, name.split("_")[-1])
        golp = capturas[base]
        apoio = (capturas["low_block"][0] if name.startswith(("crouch_", "anti_air_crouch"))
                 else capturas["jump"][len(capturas["jump"])//2] if name.startswith("air_")
                 else capturas["idle"][0])
        inicio, fim = limites_impacto(active)
        return [apoio] * inicio + manter(golp, fim - inicio) + [apoio] * (COUNT - fim)
    return manter(poses, COUNT)


def limites_impacto(active):
    indices = [i for i, boxes in enumerate(active) if boxes]
    slots = pose_slots(len(active))
    return slots[indices[0]], slots[indices[-1] + 1]


def desenhos_f2(name, active, source):
    folder = source / name
    poses = carregar_poses(folder)
    if not any(active):
        return manter(poses, COUNT)
    manifest = dict(row.split("=", 1) for row in
                    (folder / "animacao.properties").read_text(encoding="utf8").splitlines() if "=" in row)
    prep, hit = int(manifest["preparacao"]), int(manifest["ativos"])
    inicio, fim = limites_impacto(active)
    return (manter(poses[:prep], inicio) + manter(poses[prep:prep+hit], fim-inicio)
            + manter(poses[prep+hit:], COUNT-fim))


def make_atlas(task):
    pack, name, active, replacement, capturas, desenhos, destination = task
    if pack.name == "fighter_01_hd":
        frames = fotos_f1(name, active, capturas)
    elif pack.name == "fighter_02_hd":
        frames = desenhos_f2(name, active, desenhos)
    else:
        original = [sprite(pack / name / f"{name}_{i+1:03}.png") for i in range(len(active))]
        keys = prepare_keys(name, original, active, replacement)
        slots = [slot for slot, _ in keys]
        frames = [keys[np.searchsorted(slots, i, side="right") - 1][1] for i in range(COUNT)]
    atlas = Image.new("RGBA", (SIZE[0]*COLS, SIZE[1]*(COUNT//COLS)))
    for i, frame in enumerate(frames):
        if frame is None or not np.any(frame[..., 3] >= 128):
            raise ValueError(f"{pack.name}/{name}: pose visual vazia {i+1}")
        atlas.paste(Image.fromarray(frame), (i % COLS * SIZE[0], i // COLS * SIZE[1]))
    output = destination / pack.name / f"{name}.png"
    atlas.save(output, compress_level=4)
    return name, len({frame.tobytes() for frame in frames})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destino", type=Path)
    parser.add_argument("--poses", type=Path, default=POSES)
    parser.add_argument("--capturas-f1", type=Path, default=ROOT / "target/poses-fotograficas-f1")
    parser.add_argument("--desenhos-f2", type=Path, default=ROOT / "target/poses-originais-f2")
    parser.add_argument("--packs", nargs="+", choices=PACK_NAMES, default=PACK_NAMES)
    args = parser.parse_args()
    cv2.setNumThreads(1)
    substitutions = {}
    capturas = {}
    if "sintra" in args.packs:
        sheets = {sheet: read_sheet(args.poses, sheet, 3, 2) if sheet == "idle"
                  else read_sheet(args.poses, sheet)
                  for sheet in ("idle", "mov", "punch", "kick", "crouch", "air", "special", "reaction")}
        substitutions = sintra_keys(sheets)
    if "fighter_01_hd" in args.packs:
        capturas = {folder.name: carregar_poses(folder) for folder in args.capturas_f1.iterdir()
                    if folder.is_dir()}
    tasks = []
    for name in args.packs:
        pack = PACKS / name
        (args.destino / pack.name).mkdir(parents=True, exist_ok=True)
        for action, active in read_actions(pack).items():
            replacement = substitutions[action] if name == "sintra" else None
            tasks.append((pack, action, active, replacement, capturas, args.desenhos_f2, args.destino))
    with ThreadPoolExecutor(max_workers=5) as executor:
        for task, (action, distinct) in zip(tasks, executor.map(make_atlas, tasks)):
            print(f"{task[0].name}/{action}: {distinct} imagens distintas de origem", flush=True)


if __name__ == "__main__":
    main()
