"""Prepare source poses on a shared canvas before attack interpolation."""
import argparse
import json
from pathlib import Path
import shutil

import numpy as np
from PIL import Image
from preparar_ataques_30 import ATTACKS

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "output/fighter-02-hd-generated"
MASTER = ROOT / "target/f2-poses"
PACKS = ROOT / "src/main/resources/assets/textures/fighters"

# Relative head sizes measured at changes of scale on the original sheets.
# Interpolate only camera scale. A bent knee or raised arm still changes height.
LANDMARKS = {
    "stance": [(1,35),(7,37),(10,43),(12,42),(15,36),(24,35)],
    "celebration": [(1,35),(6,38),(11,46),(17,42),(22,35),(24,35)],
    "victory": [(1,37),(5,37),(9,44),(16,36),(21,32),(24,30)],
    "whirlwind_kick": [(1,32),(4,35),(8,43),(10,42),(13,35),(24,33)],
    "solar_plexus": [(1,35),(5,37),(10,42),(15,38),(24,35)],
    "mp": [(1,32),(4,35),(8,39),(12,35),(19,37),(24,32)],
    "crouch_hk": [(1,35),(3,43),(6,46),(17,47),(21,46),(24,43)],
    "crouch_mk": [(1,51),(4,58),(12,58)],
    "crouch_mp": [(1,45),(4,49),(8,44),(12,45)],
    "crouch_hp": [(1,45),(4,53),(7,45),(10,46),(12,53)],
    "anti_air_crouch_mp": [(1,44),(4,47),(8,44),(12,49)],
    "hk": [(1,31),(8,31),(13,27),(19,31),(24,30)],
}

# Ordered native poses per phase, starting from a bent-knee guard.
LOW_PHASES = {
    "crouch_mp": ((4,5,6), (7,8,9), (10,11,12)),
    "crouch_mk": ((4,5,6,7), (8,9), (10,11,12)),
    "crouch_hp": ((4,5,6), (7,8,9), (10,11,12)),
    "anti_air_crouch_mp": ((4,5,6), (7,8,9), (10,11,12)),
    "crouch_lk": ((4,5,6), (7,8,9), tuple(range(10,17))),
    "crouch_hk": ((4,5,6,7,8), tuple(range(9,16)), tuple(range(16,23))),
}


def normalized_sheet(files, action):
    poses = []
    for file in files:
        with Image.open(file) as image:
            rgba = image.convert("RGBA")
            poses.append(rgba.crop(rgba.getbbox()))
    marks = LANDMARKS.get(action, [(1,1)])
    indices, sizes = zip(*marks)
    correction = sizes[0] / np.interp(np.arange(1, len(poses)+1), indices, sizes)
    # Fit once per sequence so an extended leg never shrinks the entire body.
    scale = min(400/poses[0].height,
                420/max(p.height*k for p,k in zip(poses,correction)),
                438/max(p.width*k for p,k in zip(poses,correction)))
    for p, k in zip(poses, correction):
        im = p.resize((round(p.width*scale*k),round(p.height*scale*k)),Image.Resampling.LANCZOS)
        im = im.crop(im.getbbox())
        canvas = Image.new("RGBA",(512,448))
        canvas.paste(im,((512-im.width)//2,432-im.height))
        yield canvas


def main(recortes, master, packs):
    plans = json.loads((SOURCE/"planos-originais.json").read_text())
    for action, plan in plans.items():
        originals = recortes/action
        generated = (SOURCE/"sheets"/(action+".png")).exists()
        if not generated:
            originals = next((ROOT/"output").glob(f"fighter-02-lote-*/frames-hd/{action}"))
        files = sorted(originals.glob("*.png"))
        if len(files) != plan[0]:
            raise ValueError(f"{action}: missing original poses")
        poses = list(normalized_sheet(files, action)) if generated else None
        order = range(1,len(files)+1)
        if action in LOW_PHASES:
            phases = LOW_PHASES[action]
            order = [i for phase in phases for i in phase]
            plan = [len(order), *map(len,phases)]
        if action == "low_block":
            # The original strip rises again. Hold the low guard on release of the attack.
            order = (1,2,3,4,5,6,7,8,7,5,7,6)
        folder = master/action
        folder.mkdir(parents=True,exist_ok=True)
        for i, native in enumerate(order,1):
            name = f"{action}_{i:03}.png"
            if generated:
                poses[native-1].save(folder/name)
            else:
                shutil.copyfile(files[native-1],folder/name)
            if action not in ATTACKS:
                hd,sd = [packs/pack/action for pack in ("fighter_02_hd","fighter_02")]
                hd.mkdir(parents=True,exist_ok=True)
                sd.mkdir(parents=True,exist_ok=True)
                shutil.copyfile(folder/name,hd/name)
                with Image.open(folder/name) as image:
                    small = image.resize((128,112),Image.Resampling.LANCZOS)
                    small.paste((0,0,0,0),(0,108,128,112))
                    small.save(sd/name)
        if action != "idle":
            manifest = "".join(f"{key}={n}\n" for key,n in zip(
                ("poses","preparacao","ativos","recuperacao"),plan))
            (folder/"animacao.properties").write_text(manifest,encoding="utf8")
            if action not in ATTACKS:
                for pack in (hd,sd):
                    (pack/"animacao.properties").write_text(manifest,encoding="utf8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--recortes", type=Path, default=ROOT/"target/f2-recortes")
    parser.add_argument("--poses", type=Path, default=MASTER)
    parser.add_argument("--destino", type=Path, default=PACKS)
    args = parser.parse_args()
    main(args.recortes, args.poses, args.destino)
