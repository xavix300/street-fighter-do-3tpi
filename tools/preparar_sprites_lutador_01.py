"""Recorta as fontes do Lutador 1 para a tela HD usada pelo jogo.

Requer Pillow, NumPy, OpenCV, MediaPipe e um modelo Pose Landmarker local.
Uso: python -B tools/preparar_sprites_lutador_01.py caminho/pose_landmarker.task
"""

import argparse
from functools import partial
from pathlib import Path

import cv2
import mediapipe as mp
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
RAW = ROOT / "assets/source_frames"
REFERENCES = ROOT / "output"
DEST = ROOT / "src/main/resources/assets/textures/fighters/fighter_01_hd"
AIR = ("lp", "mp", "hp", "lk", "mk", "hk")


def photograph(path, detector):
    rgb = cv2.imread(str(path))
    rgb = cv2.cvtColor(rgb, cv2.COLOR_BGR2RGB)
    result = detector.detect(mp.Image(image_format=mp.ImageFormat.SRGB, data=rgb))
    if not result.segmentation_masks:
        raise ValueError(f"Sem silhueta em {path}")
    probability = result.segmentation_masks[0].numpy_view().squeeze()
    alpha = np.clip((probability - .30) / .45, 0, 1)
    mask = (alpha > .5).astype("uint8")
    # Conservar a silhueta principal e a transição suave junto às suas margens.
    _, labels, stats, _ = cv2.connectedComponentsWithStats(mask)
    body = 1 + np.argmax(stats[1:, cv2.CC_STAT_AREA])
    alpha *= cv2.dilate((labels == body).astype("uint8"), np.ones((7, 7), np.uint8))
    pixels = np.dstack((rgb, (alpha * 255).astype("uint8")))
    image = Image.fromarray(pixels)
    keypoints = result.pose_landmarks[0]
    hips = (keypoints[23].x + keypoints[24].x) * image.width / 2
    # A fotografia partilha a câmara com a sequência, mas cada pose tem o seu apoio.
    return image, hips


def cutout(path):
    with Image.open(path) as source:
        image = source.convert("RGBA")
    return image, None


def sheet(path, columns, rows):
    rgba = np.asarray(Image.open(path).convert("RGBA"))
    alpha = rgba[:, :, 3]
    _, labels, stats, _ = cv2.connectedComponentsWithStats((alpha > 120).astype("uint8"))
    people = sorted((i for i in range(1, len(stats)) if stats[i, 4] >= 400),
                    key=lambda i: stats[i, 1] + stats[i, 3])
    if len(people) != columns * rows:
        raise ValueError(f"Folha incompleta: {path}")
    poses = []
    for row in range(rows):
        ordered = sorted(people[row * columns:(row + 1) * columns], key=lambda i: stats[i, 0])
        for i in ordered:
            x, y, w, h, _ = stats[i]
            ys, xs = slice(max(0, y-2), y+h+2), slice(max(0, x-2), x+w+2)
            pixels = rgba[ys, xs].copy()
            pixels[:, :, 3] *= cv2.dilate((labels[ys, xs] == i).astype("uint8"), np.ones((5,5), np.uint8))
            poses.append((Image.fromarray(pixels), None))
    return poses


def bounds(pose):
    img, anchor = pose
    box = img.getchannel("A").getbbox()
    cropped = img.crop(box)
    if anchor is None:
        # The middle of the torso is steadier than the bounding box of an extended limb.
        y, x = np.where(np.asarray(cropped.getchannel("A")) > 150)
        central = x[(y >= cropped.height*.26) & (y < cropped.height*.61)]
        anchor = box[0] + np.median(central)
    return cropped, anchor - box[0]


def frame(image, anchor, scale):
    # Limit width only when the art would extend outside the common canvas.
    scale = min(scale, 224 / max(anchor, image.width - anchor))
    image = image.resize((round(image.width*scale), round(image.height*scale)), Image.Resampling.LANCZOS)
    canvas = Image.new("RGBA", (512, 448))
    canvas.paste(image, (round(256-anchor*scale), 432 - image.height))
    return canvas


def series(poses, height=400, shared=True):
    poses = [bounds(p) for p in poses]
    reference = max(image.height for image, _ in poses)
    return [frame(image, anchor, height / (reference if shared else image.height))
            for image, anchor in poses]


def save(action, frames, destination):
    folder = destination / action
    folder.mkdir(parents=True, exist_ok=True)
    for i, canvas in enumerate(frames, 1):
        canvas.save(folder / f"{action}_{i:03}.png")


def blend_sequence(frames, poses):
    return [frames[index - 1] for index in poses]


def main(model, destination=DEST, apenas_capturas=False):
    write = partial(save, destination=destination)
    options = mp.tasks.vision.PoseLandmarkerOptions(
        base_options=mp.tasks.BaseOptions(model_asset_path=str(model)),
        output_segmentation_masks=True)
    with mp.tasks.vision.PoseLandmarker.create_from_options(options) as detector:
        raw = {folder.name: [photograph(p, detector) for p in sorted(folder.glob("*.webp"))]
               for folder in sorted(RAW.iterdir()) if folder.is_dir()}
    if apenas_capturas:
        for action, poses in raw.items():
            height = {"knockout": 138, "low_block": 288}.get(action, 400)
            write(action, series(poses, height))
        return
    idle = series(raw["idle"])
    write("idle", blend_sequence(idle, (1,2,3,3,4,5,6,6,7,8,8,1)))
    for action in ("stance","walk_forward","walk_backward","taunt","victory","celebration"):
        write(action, series(raw[action]))
    write("guard", series(raw["guard"]))
    write("block", series(raw["block"]))
    write("hit", series(raw["hit"]))
    write("knockout", series(raw["knockout"], 138))
    low = series(raw["low_block"], 288)[0]
    write("low_block", [low])

    jump_sources = [cutout(REFERENCES / "air-animations/jump-clean" / f"jump_{i:03}.png")
                    for i in range(5, 13)]
    jump = [series([p], h)[0] for p,h in zip(jump_sources,(400,360,400,296,320,376,376,400))]
    jump = blend_sequence(jump, (1,2,3,4,5,5,5,5,6,7,8,8))
    write("jump", jump)
    write("jump_side", jump)

    lp = series(sheet(REFERENCES/"attack-40/sheets/lp.png",8,5))
    medium = series(sheet(REFERENCES/"mp-fluid/mp-atlas-original.png",5,4))
    hp = series(raw["hp"])
    hk = series(raw["mk"])
    write("lp",lp)
    write("mp",medium)
    write("hp",hp)
    write("hk",hk)
    crouches = {}
    for attack in AIR:
        action = "crouch_" + attack
        folder = REFERENCES/"animation-frames"/action/"generated-originals"
        poses = [cutout(f) for f in sorted(folder.glob("*.png"))]
        crouches[attack] = [low, *series(poses, 288, shared=False), low]
        write(action,crouches[attack])
        impact = series([cutout(REFERENCES/"air-animations"/f"air_{attack}-impact.png")], 352)[0]
        write("air_"+attack,[jump[3],jump[4],impact,impact,jump[4],jump[3]])
    write("crouch", [idle[0], crouches["lp"][1], low])
    for attack, source in (("lk","lk"),("mk","hk")):
        folder = REFERENCES/"animation-frames"/attack/"generated-originals"
        a,b,c = series([cutout(f) for f in sorted(folder.glob("*.png"))], 400, shared=False)
        impact = series(raw[source])[0]
        write(attack, [idle[0],a,b,impact,c,idle[0]])
    write("anti_air_mp",blend_sequence(hp,(1,5,6,7,11,14)))
    write("anti_air_crouch_mp",crouches["hp"])
    write("collarbone_breaker", medium)
    write("solar_plexus", hp)
    write("short_uppercut", blend_sequence(hp,(1,5,6,7,11,14)))
    write("axe_kick", hk)
    write("whirlwind_kick", hk)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("modelo", type=Path)
    parser.add_argument("--destino", type=Path, default=DEST)
    parser.add_argument("--apenas-capturas", action="store_true",
                        help="Recorta só as fotografias em assets/source_frames.")
    args = parser.parse_args()
    if args.apenas_capturas and args.destino.resolve() == DEST.resolve():
        parser.error("--apenas-capturas requer um --destino separado do pack de combate")
    main(args.modelo, args.destino, args.apenas_capturas)
