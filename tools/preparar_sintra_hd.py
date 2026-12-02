"""Recria os sprites HD do Sintra ou os golpes dedicados do Lutador 01."""

import argparse
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

from compilar_animacoes_hd import COUNT, LOOPS, PACKS, ROOT, SIZE, interpolate, write_atlas
from compilar_animacoes_visuais import POSES, read_sheet, sintra_keys
from preparar_transicoes_ataque import read_timeline

GROUND = 432
# Uma escala por sessão de origem conserva as proporções ao longo da ação.
SOURCE_SCALE = {
    "idle": ((0, 1, 2, 3, 4, 5), 401),
    "mov": ((0, 1, 2, 3), 397),
    "punch": ((0, 3, 7, 11), 400),
    "kick": ((0, 4, 8), 399),
    "crouch": ((1, 2, 3), 260),
    "air": ((0, 3, 7, 11), 302),
    "special": ((0, 3, 4, 7, 11), 399),
    "reaction": ((0, 1, 8, 11), 397),
}
ATTACK_SHEETS = {
    "sintra": (
        ("ataques-baixos", ("crouch_lk", "crouch_mk", "anti_air_crouch_mp"), (0, 1, 3), 260),
        ("ataques-altos", ("anti_air_mp", "air_mp", "whirlwind_kick"), (0, 1, 3), 397),
    ),
    "fighter_01_hd": (
        ("ataques-bracos", ("solar_plexus", "short_uppercut", "anti_air_mp"), (0, 4, 7), 400),
        ("ataques-rotacao", ("anti_air_crouch_mp", "whirlwind_kick", "collarbone_breaker"),
         (4, 8, 11), 400),
    ),
}


def clean_cutout(cutout):
    rgba = cutout.copy()
    alpha = rgba[:, :, 3]
    kernel = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (3, 3))
    body = (alpha >= 128).astype(np.uint8)
    interior = cv2.erode(body, kernel, iterations=3) != 0
    red, green, blue = rgba[:, :, :3].astype(np.int16).transpose(2, 0, 1)
    # Retira resíduos saturados e brancos da margem sem alterar o interior da figura.
    frio = (blue > 145) & (blue - red > 42) & ((blue - green > 24) | (green - red > 37))
    vermelho = (red > 165) & (red - green > 65) & (red - blue > 55)
    branco = (red > 226) & (green > 226) & (blue > 226)
    alpha[(frio | vermelho | branco) & ~interior] = 0
    solid = cv2.morphologyEx((alpha >= 128).astype(np.uint8), cv2.MORPH_OPEN, kernel)
    _, labels, stats, _ = cv2.connectedComponentsWithStats(solid)
    main = 1 + np.argmax(stats[1:, cv2.CC_STAT_AREA])
    region = cv2.dilate((labels == main).astype(np.uint8), kernel, iterations=2)
    alpha[region == 0] = 0
    rgba[alpha == 0, :3] = 0
    image = Image.fromarray(rgba)
    return image.crop(image.getbbox())


def place(image, scale, *, free_feet, support_x):
    factor = min(scale, 480 / image.width, 412 / image.height)
    image = image.resize((round(image.width * factor), round(image.height * factor)),
                         Image.Resampling.LANCZOS)
    solid = np.asarray(image.getchannel("A")) >= 128
    if free_feet:
        # O movimento no chão e a altura do salto são calculados pelo jogo.
        _, xs = np.nonzero(solid[image.height * 28 // 100:image.height * 58 // 100])
        x = round(257 - np.median(xs)) if xs.size else (SIZE[0] - image.width) // 2
    else:
        _, xs = np.nonzero(solid[-max(10, image.height // 18):])
        if xs.size:
            support = xs[xs <= xs.min() + max(25, image.height // 9)]
            x = round(support_x - np.median(support))
        else:
            x = (SIZE[0] - image.width) // 2
    canvas = Image.new("RGBA", SIZE)
    canvas.paste(image, (max(10, min(SIZE[0] - image.width - 10, x)), GROUND - image.height))
    return canvas


def sheet_photos(directory, name, grid, standards, height, *, free_feet=(),
                 air_height=None, support_x=178):
    path = directory / f"{name}.png"
    if not path.is_file():
        raise FileNotFoundError(path)
    cutouts = [clean_cutout(tile) for tile in read_sheet(directory, name, *grid)]
    scale = height / np.median([cutouts[i].height for i in standards])
    air_scale = scale
    if air_height is not None:
        air_scale = air_height / np.median([cutouts[i].height for i in free_feet])
    photos = []
    for i, cutout in enumerate(cutouts):
        airborne = i in free_feet
        photos.append(place(cutout, air_scale if airborne else scale,
                            free_feet=airborne, support_x=support_x))
    return photos


def source_photos(directory):
    free_feet = {"mov": range(12), "air": range(12), "reaction": range(4, 8)}
    return {
        name: sheet_photos(directory, name, (3, 2) if name == "idle" else (4, 3),
                           standards, height, free_feet=free_feet.get(name, ()))
        for name, (standards, height) in SOURCE_SCALE.items()
    }


def attack_photos(directory, pack):
    actions = {}
    support_x = 205 if pack == "fighter_01_hd" else 178
    for name, moves, standards, height in ATTACK_SHEETS[pack]:
        airborne = [row * 4 + frame for row, move in enumerate(moves)
                    if move.startswith("air_") for frame in range(4)]
        photos = sheet_photos(directory, name, (4, 3), standards, height,
                             free_feet=airborne, air_height=302 if airborne else None,
                             support_x=support_x)
        for row, move in enumerate(moves):
            guard, preparation, strike, recoil = photos[row * 4:(row + 1) * 4]
            actions[move] = ([guard, preparation, strike, recoil, guard], 2, None)
    axe = sheet_photos(directory, "axe-kick", (3, 2), (0, 5), 400, support_x=support_x)
    actions["axe_kick"] = ([axe[0], axe[1], axe[2], axe[5], axe[0]], 2, (axe[3], axe[4]))
    return actions


def schedule(poses, impact, timeline, *, loop, other_hit=None):
    slots = [i * COUNT // len(timeline) for i in range(len(timeline) + 1)]
    last = COUNT if loop else COUNT - 1
    if impact is None:
        intervals = len(poses) if loop else len(poses) - 1
        return [(round(i * last / intervals), pose) for i, pose in enumerate(poses)]

    active = [i for i, (_, hit) in enumerate(timeline) if hit]
    contact = slots[active[0]]
    recovery = slots[active[-1] + 1]
    keyframes = [(round(i * contact / impact), pose) for i, pose in enumerate(poses[:impact])]
    keyframes.append((contact, poses[impact]))
    if other_hit is not None:
        second = next(i for i in active[1:] if not timeline[i - 1][1])
        pause = next(i for i in range(active[0] + 1, second) if not timeline[i][1])
        keyframes.append((slots[pause], other_hit[0]))
        keyframes.append((slots[second], other_hit[1]))
    steps = len(poses) - impact - 2
    for i, pose in enumerate(poses[impact + 1:]):
        position = recovery if steps == 0 else round(recovery + (last - recovery) * i / steps)
        keyframes.append((position, pose))
    if steps == 0:
        keyframes.append((last, poses[-1]))
    return list(dict(keyframes).items())


def prepare(source, pack, destination, workers, only_attacks, selected):
    timelines = read_timeline(pack)
    reference = read_timeline(PACKS / "sintra") if pack.name != "sintra" else timelines
    dedicated = attack_photos(source, pack.name)
    actions = dedicated
    if pack.name == "sintra" and not only_attacks:
        sheets = source_photos(source)
        air = sheets["air"]
        original = {action: (*recipe, None) for action, recipe in sintra_keys(sheets).items()}
        original["air_lp"] = ([air[0], air[3], air[1], air[3], air[0]], 2, None)
        actions = original | actions
        if actions.keys() != timelines.keys():
            raise ValueError(f"Ações incompletas: {sorted(timelines.keys() - actions.keys())}")
    atlas_directory = destination / "poses-diretas" / pack.name
    atlas_directory.mkdir(parents=True, exist_ok=True)

    def build(action):
        poses, impact, other_hit = actions[action]
        loop = action in LOOPS
        # A passada cruza as pernas e tem menos área comum entre duas poses boas.
        overlap = .38 if action in dedicated else .42 if action.startswith("walk_") else .54

        def render(timeline):
            keys = schedule(poses, impact, timeline, loop=loop, other_hit=other_hit)
            return interpolate(keys, loop, preserve_shape=True, minimum_overlap=overlap)

        timeline = timelines[action]
        frames = render(reference[action])
        original_frames = frames if reference[action] == timeline else render(timeline)
        original_directory = destination / pack.name / action
        original_directory.mkdir(parents=True, exist_ok=True)
        for index in range(len(timeline)):
            frame = original_frames[index * COUNT // len(timeline)]
            frame.copy().save(original_directory / f"{action}_{index + 1:03d}.png", compress_level=3)
        return write_atlas(action, frames, atlas_directory)

    with ThreadPoolExecutor(max_workers=workers) as executor:
        layouts = list(executor.map(build, sorted(actions if selected is None else selected)))
    (atlas_directory / "atlas.csv").write_text("# ação;x;y;largura;altura\n" + "".join(layouts),
                                              encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destino", type=Path)
    parser.add_argument("--folhas", type=Path)
    parser.add_argument("--lutador-01", action="store_true")
    parser.add_argument("--so-golpes-dedicados", action="store_true")
    parser.add_argument("--acoes", nargs="+")
    parser.add_argument("--workers", type=int, default=4)
    args = parser.parse_args()
    cv2.setNumThreads(1)
    name = "fighter_01_hd" if args.lutador_01 else "sintra"
    source = args.folhas or (ROOT / "assets/lutador-01-poses" if args.lutador_01 else POSES)
    prepare(source, PACKS / name, args.destino, args.workers, args.so_golpes_dedicados, args.acoes)
