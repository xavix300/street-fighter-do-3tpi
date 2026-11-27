"""Valida os sprites HD e gera um CSV por frame e uma folha de contacto HTML.

Validar o jogo: python -B tools/validate_sprites.py
Reprocessar recortes HD: python -B tools/validate_sprites.py --reprocessar --origem PASTA_HD
Reprocessar as fontes: python -B tools/validate_sprites.py --reprocessar --modelo-pose MODELO.task
"""

import argparse
import base64
from collections import Counter, defaultdict
import csv
from dataclasses import dataclass, field
from html import escape
from io import BytesIO
import json
import math
from pathlib import Path
from shutil import copy2
import subprocess
import sys
from tempfile import mkdtemp

import numpy as np
from PIL import Image, ImageDraw, ImageOps

from normalizar_aparencia import (
    PROVENANCE_DIR, SPEC, SRGB_TO_LINEAR, Quadro, cor_interior, excesso_verde, medir_tons,
    preparar_pack, validar_config_aparencia,
)


TOOLS = Path(__file__).resolve().parent
ROOT = TOOLS.parent
GAME = ROOT / "src/main/resources/assets/textures/fighters"


@dataclass
class Resultado:
    personagem: str
    pasta: str
    frame: str
    motivos: dict = field(default_factory=dict)
    tamanho: str = ""
    altura: int | None = None
    margem: int | None = None
    desvio_luz: float | None = None
    contraste: float | None = None
    desvio_cor: float | None = None
    miniatura: str = ""

    @property
    def estado(self):
        return "FAIL" if self.motivos else "PASS"


def ler_alpha_e_tons(path, spec):
    with Image.open(path) as source:
        if source.format != "PNG" or source.mode != "RGBA":
            raise ValueError("Exportar como PNG RGBA com fundo transparente.")
        image = source.copy()
    box = image.getchannel("A").getbbox()
    if box is None:
        return image, None, None, None
    pixels = np.array(image.crop(box))
    tone = spec["appearance"]["tone"]
    stats = medir_tons(Quadro(path, box, pixels), tone) if (pixels[..., 3] >= tone["sample_alpha_min"]).any() else None
    return image, box, pixels, stats


def contagem_isolados(alpha, threshold):
    mask = alpha >= threshold
    padded = np.pad(mask, 1)
    height, width = mask.shape
    neighbors = np.zeros_like(mask)
    for dy in range(3):
        for dx in range(3):
            if (dy, dx) != (1, 1):
                neighbors |= padded[dy:dy + height, dx:dx + width]
    return int(np.count_nonzero(mask & ~neighbors))


def contar_halo(pixels, config):
    alpha, rgb = pixels[..., 3], pixels[..., :3]
    # Rever apenas os píxeis verdes na orla que contrastam com uma cor interior próxima.
    excess = rgb[..., 1].astype(np.int16) - np.maximum(rgb[..., 0], rgb[..., 2])
    bound = config["green_excess_min"]
    y, x = np.where((alpha >= 16) & (alpha < config["alpha_max"]) & (excess >= round(255 * bound)))
    if not x.size:
        return 0
    interior = cor_interior(pixels, y, x, config)
    delta = excess[y, x] / 255 - np.maximum(0, excesso_verde(interior))
    return int(np.count_nonzero(delta > bound))


def verificar_acabamento(result, image, original, spec):
    with Image.open(original) as before:
        if (before.mode != "RGBA" or before.size != image.size
                or before.getchannel("A").tobytes() != image.getchannel("A").tobytes()):
            result.motivos["ACABAMENTO_ALFA"] = "O acabamento mudou a máscara. Verifica se foi acrescentado um contorno ou alterado o recorte."
            return
        box = image.getchannel("A").getbbox()
        raw, finished = np.asarray(before.crop(box)), np.asarray(image.crop(box))
    sample = (raw[..., 3] >= spec["appearance"]["tone"]["sample_alpha_min"])
    sample &= (raw[..., :3].max(axis=2) >= 48) & (finished[..., :3].max(axis=2) >= 48)
    if not sample.any():
        return
    first = SRGB_TO_LINEAR[raw[..., :3][sample]]
    final = SRGB_TO_LINEAR[finished[..., :3][sample]]
    first /= first.sum(axis=1, keepdims=True)
    final /= final.sum(axis=1, keepdims=True)
    result.desvio_cor = float(np.percentile(np.max(np.abs(first - final), axis=1), 95))
    if result.desvio_cor > spec["validation"]["chromaticity_p95_tolerance"]:
        result.motivos["COR"] = f"Desvio de cromaticidade de {result.desvio_cor:.3f}. Mantém as cores do vestuário."


def reconstruir_alpha(pack, manifest, record, scale, spec):
    entry = manifest["registos"][record["registo"]]
    anchor = entry["pivo_origem"]
    if not isinstance(anchor, list) or len(anchor) != 2 or not all(math.isfinite(p) for p in anchor):
        raise ValueError("Indica um pivô de origem bidimensional válido no registo da captura.")
    if record["corte"] is not False:
        raise ValueError("A fonte tem corte ou o estado do recorte não foi confirmado.")
    path = (pack / record["recorte"]).resolve()
    if not path.is_relative_to((pack / PROVENANCE_DIR).resolve()):
        raise ValueError(f"O recorte de origem deve ficar em {PROVENANCE_DIR}/ dentro do pack.")
    with Image.open(path) as source:
        if source.mode != "RGBA" or list(source.size) != entry["canvas_origem"]:
            raise ValueError("O recorte RGBA deve usar o canvas registado da captura.")
        alpha = source.getchannel("A")
    facing = record["orientacao"]
    if facing != spec["orientation"]["facing"]:
        if facing != "left" or not spec["orientation"]["mirror_confirmed_left_facing_sources"]:
            raise ValueError("Confirma a orientação da pose de origem antes de a espelhar.")
        alpha = ImageOps.mirror(alpha)
        anchor = [alpha.width - anchor[0], anchor[1]]
    box = alpha.getbbox()
    if box is None or min(box[0], box[1], alpha.width - box[2], alpha.height - box[3]) <= 0:
        raise ValueError("A silhueta de origem está vazia ou toca no limite do recorte.")
    if not (0 <= anchor[0] <= alpha.width and 0 <= anchor[1] <= alpha.height):
        raise ValueError("O pivô de origem deve ficar dentro do canvas registado.")
    pivot, canvas = spec["alignment"]["pivot"], spec["canvas"]
    left = round(pivot["x"] + (box[0] - anchor[0]) * scale)
    top = round(pivot["y"] + (box[1] - anchor[1]) * scale)
    width, height = round((box[2] - box[0]) * scale), round((box[3] - box[1]) * scale)
    margin = canvas["minimum_margin_px"]
    if (min(width, height) <= 0 or
            min(left, top, canvas["width"] - left - width, canvas["height"] - top - height) < margin):
        raise ValueError("A escala fixa e o pivô colocam parte da silhueta fora da margem. Refaz o recorte de origem.")
    expected = Image.new("L", (canvas["width"], canvas["height"]))
    expected.paste(alpha.crop(box).resize((width, height), Image.Resampling.LANCZOS), (left, top))
    return expected


def verificar_geometria(result, alpha, pack, manifest, scale, spec):
    record = manifest.get("frames", {}).get(f"{result.pasta}/{result.frame}")
    if record is None:
        result.motivos["GEOMETRIA_SEM_ORIGEM"] = "Regista recorte, pivô da captura e orientação para verificar escala e alinhamento."
        return
    try:
        expected = reconstruir_alpha(pack, manifest, record, scale, spec)
    except (ValueError, OSError, TypeError, KeyError) as error:
        result.motivos["GEOMETRIA_ORIGEM"] = str(error)
        return
    check = spec["validation"]
    expected_box = expected.getbbox()
    if expected_box is None:
        result.motivos["GEOMETRIA_SILHUETA"] = "A silhueta de origem desaparece à escala da personagem."
        return
    difference = max(abs(a - b) for a, b in zip(alpha.getbbox(), expected_box))
    if difference > check["geometry_position_tolerance_px"]:
        result.motivos["GEOMETRIA_POSICAO"] = f"Caixa da silhueta diverge {difference} px da projeção com escala fixa e pivô."
    mismatch = diferenca_mascaras(alpha, expected, check["alpha_solid_min"])
    if mismatch > check["geometry_mask_mismatch_max"]:
        result.motivos["GEOMETRIA_SILHUETA"] = f"{mismatch:.1%} de divergência face à silhueta da origem registada."


def diferenca_mascaras(alpha, expected, limit):
    current, reference = np.asarray(alpha) >= limit, np.asarray(expected) >= limit
    return np.count_nonzero(current ^ reference) / max(1, np.count_nonzero(current | reference))


def verificar_caixas_herdadas(result, alpha, jogo, spec):
    check = spec["validation"]
    try:
        with Image.open(jogo) as image:
            if image.size != alpha.size:
                result.motivos["REVER_CAIXAS"] = "O canvas mudou face à pose que define as caixas do combate."
                return
            mismatch = diferenca_mascaras(alpha, image.getchannel("A"), check["combat_mask_alpha_min"])
    except OSError:
        result.motivos["REVER_CAIXAS"] = "Falta a imagem de jogo que serviu de referência às caixas."
        return
    if mismatch > check["geometry_mask_mismatch_max"]:
        result.motivos["REVER_CAIXAS"] = f"A máscara mudou {mismatch:.1%} face à pose de jogo. Revê as caixas do combate."


def ler_timeline(path):
    expected = set()
    counts = {}
    with path.open(encoding="utf-8", newline="") as source:
        for line, row in enumerate(csv.reader(source, delimiter=";"), 1):
            if not row or not row[0].strip() or row[0].lstrip().startswith("#"):
                continue
            if len(row) != 12 or not row[0].replace("_", "").isalnum():
                raise ValueError(f"{path.name}, linha {line}: registo de combate inválido")
            action, index, ticks = row[0].lower(), int(row[1]), int(row[2])
            if min(index, ticks) < 1 or counts.setdefault((action, index), ticks) != ticks:
                raise ValueError(f"{path.name}, linha {line}: índice ou duração inválidos")
            expected.add(f"{action}/{action}_{index:03}.png")
    if not expected:
        raise ValueError(f"{path.name}: sem poses de combate")
    for action in {name for name, _ in counts}:
        poses = sorted(index for name, index in counts if name == action)
        if poses != list(range(1, len(poses) + 1)):
            raise ValueError(f"{path.name}: existem poses em falta em {action}")
    return expected


def miniatura(image, spec):
    canvas = spec["canvas"]
    width = 114
    height = round(width * canvas["height"] / canvas["width"])
    tile = Image.new("RGB", (width, height), "#33465a")
    if image is not None:
        sprite = ImageOps.contain(image.convert("RGBA"), tile.size, Image.Resampling.LANCZOS)
        tile.paste(sprite, ((width - sprite.width) // 2, (height - sprite.height) // 2), sprite)
    else:
        ImageDraw.Draw(tile).text((9, 12), "SEM IMAGEM", fill="#f5c9c4")
    pivot, baseline = spec["alignment"]["pivot"], spec["alignment"]["baseline_y"]
    d = ImageDraw.Draw(tile)
    x = round(width * pivot["x"] / canvas["width"])
    y = min(height - 1, round(height * baseline / canvas["height"]))
    head = round(height * (baseline - spec["scale"]["idle_target_height_px"]) / canvas["height"])
    d.line((0, head, width - 1, head), fill="#80dfcb")
    d.line((0, y, width - 1, y), fill="#f7aa62")
    for v in range(max(0, head), y, 7):
        d.line((x, v, x, min(v + 3, y)), fill="#b3c5d6")
    d.ellipse((x-2, y-2, x+2, y+2), fill="#fff1dd")
    data = BytesIO()
    tile.save(data, "JPEG", quality=78)
    return base64.b64encode(data.getvalue()).decode("ascii")


def validar_frame(path, result, spec, reference, pack, geometry, scale, original, jogo):
    image = None
    try:
        image, box, pixels, stats = ler_alpha_e_tons(path, spec)
        size = (spec["canvas"]["width"], spec["canvas"]["height"])
        result.tamanho = f"{image.width}x{image.height}"
        if image.size != size:
            result.motivos["CANVAS"] = f"Usa o canvas {size[0]} × {size[1]} px."
        if box is None:
            result.motivos["SEM_SILHUETA"] = "Refaz o recorte. O frame está totalmente transparente."
        else:
            result.altura = box[3] - box[1]
            result.margem = min(box[0], box[1], image.width - box[2], image.height - box[3])
            if result.margem < spec["canvas"]["minimum_margin_px"]:
                result.motivos["MARGEM"] = f"Margem de {result.margem} px. Revê a fonte e o pivô antes de reenquadrar."
            alpha = image.getchannel("A")
            if image.size == size:
                verificar_geometria(result, alpha, pack, geometry, scale, spec)
            if jogo is not None:
                verificar_caixas_herdadas(result, alpha, jogo, spec)
            rgba = np.asarray(image)
            rgb_present = rgba[..., 0] | rgba[..., 1] | rgba[..., 2]
            if np.any((rgba[..., 3] == 0) & (rgb_present != 0)):
                result.motivos["RGB_TRANSPARENTE"] = "Limpa os canais de cor sob os píxeis totalmente transparentes."
            check = spec["validation"]
            isolated = contagem_isolados(pixels[...,3], check["alpha_solid_min"])
            if isolated > check["isolated_opaque_pixels_max"]:
                result.motivos["PIXEIS_SOLTOS"] = f"{isolated} píxeis opacos isolados. Revê a máscara do fundo."
            halos = contar_halo(pixels, spec["appearance"]["halo_cleanup"])
            if halos > check["green_halo_pixels_max"]:
                result.motivos["HALO_VERDE"] = f"{halos} píxeis verdes na orla. Revê o despill no recorte de origem."
            if stats is None or reference is None:
                result.motivos["TONS_SEM_REFERENCIA"] = "Faltam píxeis opacos no frame ou um idle válido para calibrar a luz."
            else:
                result.desvio_luz = float(stats[1] - reference[1])
                result.contraste = float((stats[2] - stats[0]) / max(.08, reference[2] - reference[0]))
                if abs(result.desvio_luz) > check["brightness_tolerance_stops"]:
                    result.motivos["BRILHO"] = f"Desvio de {result.desvio_luz:+.2f} stops em relação ao idle. Revê a exposição da fonte."
                low, high = check["contrast_ratio_range"]
                if not low <= result.contraste <= high:
                    result.motivos["CONTRASTE"] = f"Contraste de {result.contraste:.2f}× o do idle. Revê a iluminação da fonte."
            if original is not None:
                try:
                    verificar_acabamento(result, image, original, spec)
                except OSError:
                    result.motivos["ACABAMENTO_SEM_REFERENCIA"] = "Falta o recorte correspondente antes do acabamento."
    except (OSError, ValueError) as error:
        result.motivos["IMAGEM"] = str(error)
    result.miniatura = miniatura(image, spec)


def validar_pack(root, character, spec, original_root, game_reference=None):
    pack = root / f"{character}_hd"
    actual = {p.relative_to(pack).as_posix() for p in pack.glob("*/*.png") if p.parent.name != PROVENANCE_DIR}
    issues = {}
    expected = set()
    try:
        expected = ler_timeline(pack / "combate.csv")
    except (OSError, ValueError) as error:
        issues["TIMELINE"] = f"Sem lista de poses de combate válida: {error}"
    geometry_file = pack / "geometria.json"
    geometry = {}
    if geometry_file.exists():
        try:
            geometry = json.loads(geometry_file.read_text(encoding="utf8"))
            if (geometry.get("schema_version") != 1 or not isinstance(geometry.get("frames"), dict)
                    or not isinstance(geometry.get("registos"), dict)):
                raise ValueError("geometria.json requer schema_version 1, frames e registos.")
        except (OSError, ValueError, AttributeError) as error:
            geometry = {}
            issues["MANIFESTO_GEOMETRIA"] = str(error)

    idle_name = spec["appearance"]["tone"]["reference_action"]
    measurements, idle_heights = [], []
    size = (spec["canvas"]["width"], spec["canvas"]["height"])
    for name in sorted(actual):
        if not name.startswith(f"{idle_name}/"):
            continue
        try:
            image, box, _, stats = ler_alpha_e_tons(pack / name, spec)
            if image.size == size and box and stats is not None:
                measurements.append(stats)
                minimum = spec["scale"]["silhouette_alpha_min"]
                silhouette = image.getchannel("A").point(lambda a: 255 if a >= minimum else 0).getbbox()
                if silhouette:
                    idle_heights.append(silhouette[3] - silhouette[1])
        except (OSError, ValueError):
            continue
    reference = np.median(measurements, axis=0) if measurements else None
    scale = spec["characters"][character]["scale_factor"]
    target_height = spec["scale"]["idle_target_height_px"]
    if not actual and not expected:
        issues["PACK_VAZIO"] = f"Sem sprites em {pack}."
    if not measurements:
        issues["IDLE_EM_FALTA"] = "Falta uma sequência idle válida."

    results = []
    for name in sorted(actual | expected):
        action, file = name.split("/", 1)
        result = Resultado(character, action, file)
        result.motivos.update(issues)
        if name not in actual:
            result.motivos["FALTA_FRAME"] = "A pose está nos dados de combate. Recupera o PNG correspondente."
            result.miniatura = miniatura(None, spec)
        else:
            if expected and name not in expected:
                result.motivos["SEM_POSE_COMBATE"] = "O PNG não tem pose correspondente no combate.csv."
            original = original_root / pack.name / name if original_root else None
            jogo = game_reference / pack.name / name if game_reference else None
            validar_frame(pack / name, result, spec, reference, pack, geometry, scale, original, jogo)
            if action == idle_name and idle_heights:
                height = max(idle_heights)
                if abs(height - target_height) > spec["validation"]["idle_height_tolerance_px"]:
                    result.motivos["ALTURA_IDLE"] = f"Idle de referência mede {height} px. A especificação pede {target_height} px."
        results.append(result)
    return results, issues


def escrever_relatorio(results, issues, destination, spec, root):
    with (destination / "resultado.csv").open("w", encoding="utf-8-sig", newline="") as report:
        writer = csv.writer(report, delimiter=";")
        writer.writerow(("lutador", "acao", "frame", "estado", "codigos", "motivos", "canvas",
                         "altura_px", "margem_px", "luz_stops", "contraste_relativo", "desvio_cor_p95"))
        for r in results:
            writer.writerow((r.personagem, r.pasta, r.frame, r.estado, ", ".join(r.motivos),
                             " | ".join(r.motivos.values()), r.tamanho, r.altura, r.margem,
                             None if r.desvio_luz is None else round(r.desvio_luz, 3),
                             None if r.contraste is None else round(r.contraste, 3),
                             None if r.desvio_cor is None else round(r.desvio_cor, 4)))
    counts = Counter(r.estado for r in results)
    summary = {
        "lote": str(root), "frames": len(results), "PASS": counts["PASS"], "FAIL": counts["FAIL"],
        "motivos": dict(Counter(code for r in results for code in r.motivos)),
        "problemas_dos_packs": issues,
    }
    (destination / "resumo.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf8")
    escrever_folha(results, destination, spec, counts)
    return counts


def escrever_folha(results, destination, spec, counts):
    actions = defaultdict(lambda: defaultdict(list))
    for r in results:
        actions[r.pasta][r.personagem].append(r)
    pack_names = tuple(spec["characters"])
    html = [
        """<!doctype html><html lang="pt"><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Validação dos sprites · TPI Fighter</title><style>
*{box-sizing:border-box}body{background:#111c26;color:#eff3f8;font:15px/1.5 Segoe UI,sans-serif;margin:0}
main{max-width:1450px;margin:auto;padding:27px}h1{font-size:36px;letter-spacing:-.03em;margin:0}
p{color:#bdccdc}a,.ok{color:#80dfcb}.bad{color:#ffb3a6}
details{margin:7px 0;border:1px solid #3a4e61;border-radius:7px;background:#182633}
summary{padding:8px 12px;cursor:pointer}.pair{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px;padding:12px}
.frames{display:grid;grid-template-columns:repeat(auto-fill,minmax(114px,1fr));gap:6px}
figure{margin:0;border:1px solid #3b536a;min-width:0}img{width:100%;display:block}
figcaption{padding:4px;font-size:11px}.notes{font-size:10px;color:#d5c8c5;overflow-wrap:anywhere}
input{padding:8px 12px;background:#253647;border:1px solid #4e6478;color:#fff;border-radius:6px}
@media(max-width:640px){main{padding:12px}.pair{gap:6px;padding:6px}.frames{grid-template-columns:repeat(auto-fill,minmax(90px,1fr))}}
</style><main><h1>Validação dos sprites</h1>""",
        f"<p>{len(results)} frames · <span class='ok'>{counts['PASS']} PASS</span> · "
        f"<span class='bad'>{counts['FAIL']} FAIL</span> · <a href='resultado.csv'>Tabela por frame</a></p>",
        "<p>Verde · altura de referência em idle. Laranja · baseline. Linha tracejada e ponto · pivô nominal.</p>"
        "<input id='filtro' aria-label='Filtrar animação' placeholder='Filtrar animação…'>",
    ]
    for action, packs in sorted(actions.items(), key=lambda item: (item[0] != "idle", item[0])):
        total = sum(len(frames) for frames in packs.values())
        failed = sum(bool(r.motivos) for frames in packs.values() for r in frames)
        html.append(f'<details data-acao="{escape(action)}" {"open" if action == "idle" else ""}><summary>'
                    f'{escape(action)} · {total} frames · {failed} FAIL</summary><div class="pair">')
        for i, character in enumerate(pack_names, 1):
            html.append(f'<section><h3>Lutador {i}</h3><div class="frames">')
            for r in packs.get(character, []):
                reasons = escape(" | ".join(r.motivos.values()))
                image = f'data:image/jpeg;base64,{r.miniatura}'
                state_class = "bad" if r.motivos else "ok"
                html.append(f'<figure title="{reasons}"><img alt="{escape(r.frame)}" loading="lazy" src="{image}">'
                            f'<figcaption>{escape(r.frame)} · <b class="{state_class}">{r.estado}</b>'
                            f'<div class="notes">{escape(", ".join(r.motivos))}</div></figcaption></figure>')
            html.append("</div></section>")
        html.append("</div></details>")
    html.append("""</main><script>
document.getElementById('filtro').addEventListener('input', e => {
const value = e.target.value.toLowerCase().trim();
for (const row of document.querySelectorAll('[data-acao]')) {
    row.hidden = !row.dataset.acao.includes(value);
    if (value && !row.hidden) row.open = true;
}
});
</script></html>""")
    (destination / "contact-sheet.html").write_text("".join(html), encoding="utf8")


def reprocessar_fontes(run, model, spec):
    cutouts, keys, staging = (run / name for name in ("recortes", "poses", "hd-origem"))
    script = ROOT / "output/fighter-02-hd-generated/processar_sheets.py"
    steps = (
        (TOOLS / "preparar_sprites_lutador_01.py", model, "--destino", staging / "fighter_01_hd"),
        (script, "--destino", cutouts),
        (TOOLS / "normalizar_poses.py", "--recortes", cutouts, "--poses", keys, "--destino", staging),
        (TOOLS / "preparar_ataques_30.py", keys, staging),
    )
    for command in steps:
        subprocess.run([sys.executable, "-B", *map(str, command)], cwd=ROOT, check=True)
    for character in spec["characters"]:
        pack = f"{character}_hd"
        timeline = GAME / pack / "combate.csv"
        if timeline.is_file():
            copy2(timeline, staging / pack / "combate.csv")
    return staging


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--origem", type=Path, help="Pasta com os packs HD.")
    parser.add_argument("--saida", type=Path, default=ROOT / "target/sprites-validacao")
    parser.add_argument("--referencia", type=Path, help="Packs antes do acabamento, para comparar cor e alfa.")
    parser.add_argument("--reprocessar", action="store_true", help="Prepara um lote novo antes de validar.")
    parser.add_argument("--modelo-pose", type=Path, help="Modelo .task já instalado, para reprocessar as fotos e folhas.")
    args = parser.parse_args()
    if args.modelo_pose and (not args.reprocessar or args.origem or not args.modelo_pose.is_file()):
        parser.error("Indica um modelo .task existente com --reprocessar e sem --origem.")
    if args.reprocessar and not (args.origem or args.modelo_pose):
        parser.error("Para reprocessar, indica --origem (recortes HD) ou --modelo-pose (fotos e folhas).")
    if args.referencia and (args.reprocessar or not args.referencia.is_dir()):
        parser.error("--referencia requer uma pasta existente e validação sem reprocessamento.")
    try:
        spec = json.loads(SPEC.read_text(encoding="utf8"))
        validar_config_aparencia(spec["appearance"])
        pivot, canvas = spec["alignment"]["pivot"], spec["canvas"]
        if pivot["x"] * 2 != canvas["width"] or pivot["y"] != spec["alignment"]["baseline_y"]:
            raise ValueError("O pivô deve estar no centro horizontal e na baseline.")
        for character, config in spec["characters"].items():
            expected = spec["scale"]["idle_target_height_px"] / config["idle_calibration"]["source_idle_height_px"]
            if not math.isclose(config["scale_factor"], expected, rel_tol=1e-9):
                raise ValueError(f"Fator de escala incompatível com a referência idle de {character}.")
    except (OSError, ValueError, KeyError, ZeroDivisionError, TypeError) as error:
        parser.error(f"Especificação inválida: {error}")
    destination = args.saida.resolve()
    if destination.is_relative_to(GAME.resolve()):
        parser.error("Escolhe uma saída fora da pasta de recursos de combate.")
    source = (args.origem or GAME).resolve()
    if args.origem and not source.is_dir():
        parser.error("A pasta de origem não existe.")
    destination.mkdir(parents=True, exist_ok=True)
    run = Path(mkdtemp(prefix="lote-", dir=destination))
    pipeline_issue = None
    original = args.referencia.resolve() if args.referencia else None
    if args.modelo_pose:
        try:
            source = reprocessar_fontes(run, args.modelo_pose.resolve(), spec)
        except (OSError, subprocess.CalledProcessError) as error:
            source = run / "hd-origem"
            pipeline_issue = f"Falhou o recorte das fontes: {error}"
    if args.reprocessar and not pipeline_issue:
        prepared = run / "processados"
        try:
            for character in spec["characters"]:
                pack = f"{character}_hd"
                preparar_pack(source / pack, prepared / pack, spec)
            original, source = source, prepared
        except (OSError, ValueError) as error:
            pipeline_issue = f"Falhou o acabamento: {error}. O relatório usa os recortes de entrada."

    results, issues = [], {}
    for character in spec["characters"]:
        rows, issues[character] = validar_pack(source, character, spec, original,
                                               GAME if args.modelo_pose else None)
        results.extend(rows)
    if pipeline_issue:
        issues["pipeline"] = {"PROCESSAMENTO": pipeline_issue}
        print(pipeline_issue, file=sys.stderr)
    counts = escrever_relatorio(results, issues, run, spec, source)
    print(f"{len(results)} frames · {counts['PASS']} PASS · {counts['FAIL']} FAIL\nRelatórios: {run}")
    return int(bool(counts["FAIL"] or any(issues.values())))


if __name__ == "__main__":
    raise SystemExit(main())
