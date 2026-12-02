"""Compila 60 amostras RGBA de 512 × 448 por animação, a partir dos packs do jogo.

Uso: python -B tools/compilar_animacoes_hd.py target/atlas-hd
Requer Pillow, NumPy e OpenCV.
"""

import argparse
from concurrent.futures import ThreadPoolExecutor
from itertools import groupby
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

from compilar_animacoes_visuais import COUNT, PACK_NAMES, PACKS, ROOT, read_sheet
from preparar_ataques_30 import inbetweens
from preparar_transicoes_ataque import read_timeline

SIZE = (512, 448)
COLUMNS = 8
LOOPS = {"idle", "stance", "guard", "walk_forward", "walk_backward"}


def load_pose(pack, action, index):
    path = pack / action / f"{action}_{index + 1:03d}.png"
    with Image.open(path) as source:
        image = source.convert("RGBA")
    if image.size != SIZE or image.getbbox() is None:
        raise ValueError(f"Pose HD inválida: {path}")
    return image


def bounds(poses, margin=4):
    boxes = [pose.getbbox() for pose in poses]
    return (
        max(0, min(box[0] for box in boxes) - margin),
        max(0, min(box[1] for box in boxes) - margin),
        min(SIZE[0], max(box[2] for box in boxes) + margin),
        min(SIZE[1], max(box[3] for box in boxes) + margin),
    )


def reactions_fighter_one():
    cutouts = read_sheet(ROOT / "assets/lutador-01-poses", "defesa-reacoes")
    factor = 400 / max(pose.shape[0] for pose in cutouts[:4])
    poses = []
    for cutout in cutouts:
        full = Image.new("RGBA", SIZE)
        image = Image.fromarray(cutout)
        scale = min(factor, 480 / image.width, 416 / image.height)
        image = image.resize((round(image.width * scale), round(image.height * scale)), Image.Resampling.LANCZOS)
        full.paste(image, ((SIZE[0] - image.width) // 2, 432 - image.height))
        poses.append(full)
    return {
        "guard": poses[:2],
        "block": [poses[i] for i in (0, 1, 2, 3)],
        "low_block": [poses[5]],
        "hit": [poses[i] for i in (3, 7, 3)],
        "knockout": [poses[i] for i in (3, 8, 9, 10, 11)],
    }


def phases(timeline):
    return [(hit, len(list(group))) for hit, group in groupby(timeline, key=lambda entry: entry[1])]


def slots_for_phases(poses, source, reference):
    """Faz coincidir cada janela de impacto com a usada pelos três lutadores."""
    source_phases, target_phases = phases(source), phases(reference)
    if [hit for hit, _ in source_phases] != [hit for hit, _ in target_phases]:
        # Algumas animações de origem incluem pausas próprias na fase ativa.
        def collapse(timeline):
            hits = [i for i, (_, hit) in enumerate(timeline) if hit]
            return [(False, hits[0]), (True, hits[-1] - hits[0] + 1), (False, len(timeline) - hits[-1] - 1)]

        source_phases, target_phases = collapse(source), collapse(reference)
    drawn = []
    source_start = target_start = 0
    for (_, source_len), (_, target_len) in zip(source_phases, target_phases, strict=True):
        first = target_start * COUNT // len(reference)
        last = (target_start + target_len) * COUNT // len(reference)
        for index in range(source_len):
            slot = first + index * (last - first) // source_len
            if not drawn or slot > drawn[-1][0]:
                drawn.append((slot, poses[source_start + index]))
        source_start += source_len
        target_start += target_len
    return drawn


def silhouette(image):
    return (np.asarray(image.getchannel("A")) >= 128).astype(np.uint8)


def intact_silhouette(image, areas):
    mask = silhouette(image)
    area = np.count_nonzero(mask)
    if not .86 * min(areas) <= area <= 1.14 * max(areas):
        return False
    _, _, parts, _ = cv2.connectedComponentsWithStats(mask)
    if len(parts) < 2 or parts[1:, cv2.CC_STAT_AREA].max() < .975 * area:
        return False
    opened = cv2.morphologyEx(mask, cv2.MORPH_OPEN, np.ones((4, 4), dtype=np.uint8))
    return np.count_nonzero(mask & ~opened) <= .025 * area


def interpolate(keys, loop, *, preserve_shape=False, minimum_overlap=.54):
    if len(keys) == 1:
        return [keys[0][1]] * COUNT
    endpoint = keys[0][1] if loop else keys[-1][1]
    frames = []
    for (first, a), (last, b) in zip(keys, [*keys[1:], (COUNT, endpoint)]):
        divisions = last - first
        frames.append(a)
        box = bounds((a, b), margin=20)
        a, b = a.crop(box), b.crop(box)
        if a.tobytes() == b.tobytes():
            frames.extend([frames[-1]] * (divisions - 1))
            continue
        if preserve_shape:
            mask_a, mask_b = silhouette(a), silhouette(b)
            areas = (np.count_nonzero(mask_a), np.count_nonzero(mask_b))
            if np.count_nonzero(mask_a & mask_b) < minimum_overlap * np.count_nonzero(mask_a | mask_b):
                frames.extend([frames[-1]] * (divisions - 1))
                continue
        for tile in inbetweens(a, b, divisions, baseline=None):
            if preserve_shape and not intact_silhouette(tile, areas):
                frames.append(frames[-1])
                continue
            canvas = Image.new("RGBA", SIZE)
            canvas.paste(tile, box[:2])
            frames.append(canvas)
    if len(frames) != COUNT:
        raise ValueError(f"A sequência tem {len(frames)} fotogramas, em vez de {COUNT}")
    return frames


def read_keys(pack, action, source, reference, reactions):
    if action in reactions:
        poses = reactions[action]
        if len(poses) == 1:
            return [(0, poses[0])]
        # Reserva o fim das reações para manter a última postura.
        length = COUNT if action in LOOPS else COUNT - 1
        divisions = len(poses) if action in LOOPS else len(poses) - 1
        return [(i * length // divisions, pose) for i, pose in enumerate(poses)]
    poses = [load_pose(pack, action, i) for i in range(len(source))]
    if pack.name == "fighter_02_hd" and action in {"crouch", "low_block"}:
        descent = (0, 2, 4, 10, 11) if action == "crouch" else (0, 2, 4, 5, 11)
        return [(i * COUNT // len(poses), poses[i]) for i in descent]
    if any(hit for _, hit in source):
        return slots_for_phases(poses, source, reference)
    return [(i * COUNT // len(poses), pose) for i, pose in enumerate(poses)]


def write_atlas(action, frames, destination):
    left, top, right, bottom = bounds(frames)
    width, height = right - left, bottom - top
    rows = (COUNT + COLUMNS - 1) // COLUMNS
    atlas = Image.new("RGBA", (width * COLUMNS, height * rows))
    for index, pose in enumerate(frames):
        tile = pose.crop((left, top, right, bottom))
        atlas.paste(tile, (index % COLUMNS * width, index // COLUMNS * height))
    atlas.save(destination / f"{action}.png", compress_level=3)
    distinct = len({pose.tobytes() for pose in frames})
    print(f"{destination.name}/{action}: {distinct}/{COUNT} fotogramas distintos", flush=True)
    return f"{action};{left};{top};{width};{height}\n"


def compile_pack(pack, reference, destination, workers, selected):
    destination.mkdir(parents=True, exist_ok=True)
    timelines = read_timeline(pack)
    reactions = reactions_fighter_one() if pack.name == "fighter_01_hd" else {}

    def compile_action(action):
        source = timelines[action]
        keys = read_keys(pack, action, source, reference[action], reactions)
        frames = interpolate(keys, action in LOOPS, preserve_shape=pack.name == "sintra")
        return write_atlas(action, frames, destination)

    actions = sorted(timelines if selected is None else selected)
    with ThreadPoolExecutor(max_workers=workers) as executor:
        entries = list(executor.map(compile_action, actions))
    (destination / "atlas.csv").write_text("# ação;x;y;largura;altura\n" + "".join(entries), encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destino", type=Path)
    parser.add_argument("--packs", nargs="+", choices=PACK_NAMES, default=PACK_NAMES)
    parser.add_argument("--acoes", nargs="+")
    parser.add_argument("--workers", type=int, default=4)
    args = parser.parse_args()
    cv2.setNumThreads(1)
    reference = read_timeline(PACKS / "sintra")
    for pack in args.packs:
        compile_pack(PACKS / pack, reference, args.destino / pack, args.workers, args.acoes)


if __name__ == "__main__":
    main()
