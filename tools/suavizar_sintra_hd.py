"""Interpola os atlas compactos do Sintra produzidos por afinar_normais_hd.py."""

import argparse
import csv
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

from afinar_normais_hd import COLUMNS, DENSIDADE, mascara_jogo, superficie_de_impacto
from ajustar_caixas_hd import CONTACTS, PACKS, hurtboxes, read_layout, snap_contact

SINTRA = "sintra"
QUADRO = (128 * DENSIDADE, 112 * DENSIDADE)
# Pontos em unidades do jogo: topo e face, ombros, cotovelo/punho da guarda,
# cotovelo/punho da frente, anca, joelho/tornozelo/biqueira de cada perna.
GUARDA = ((66, 36), (70, 48), (54, 58), (68, 57), (54, 70), (68, 63), (77, 70), (80, 64),
          (53, 81), (47, 89), (44, 102), (48, 105), (79, 85), (68, 99), (75, 101))
LP = ((64, 35), (68, 48), (52, 57), (66, 58), (50, 70), (63, 62), (81, 59), (95, 56),
      (51, 82), (46, 89), (44, 102), (48, 105), (85, 86), (69, 99), (78, 101))
MP = ((57, 35), (62, 46), (49, 57), (62, 53), (47, 69), (55, 60), (83, 53), (108, 52),
      (49, 81), (46, 90), (44, 102), (48, 105), (80, 84), (68, 97), (77, 100))
MP_VOLTA = ((63, 35), (68, 47), (52, 57), (65, 56), (50, 70), (62, 62), (79, 58), (95, 56),
            (52, 82), (46, 89), (44, 102), (48, 105), (84, 86), (69, 98), (78, 101))
HP_CARGA = ((67, 44), (71, 55), (54, 64), (68, 62), (54, 74), (67, 69), (76, 76), (79, 69),
            (53, 83), (48, 90), (46, 102), (49, 105), (80, 85), (70, 99), (77, 101))
HP = ((60, 34), (65, 44), (54, 54), (65, 53), (53, 64), (59, 57), (81, 51), (86, 38),
      (55, 77), (55, 86), (49, 101), (53, 104), (75, 81), (68, 100), (76, 102))
LK_CARGA = ((54, 36), (59, 48), (44, 56), (54, 56), (44, 69), (57, 60), (61, 67), (64, 58),
            (41, 82), (51, 90), (43, 102), (48, 105), (59, 84), (49, 100), (55, 104))
LK = ((54, 38), (59, 50), (44, 57), (52, 57), (45, 70), (55, 61), (60, 68), (64, 60),
      (40, 84), (53, 92), (45, 102), (52, 105), (62, 88), (75, 98), (82, 98))
MK_GUARDA = ((55, 36), (61, 48), (47, 57), (58, 57), (47, 69), (60, 61), (64, 65), (68, 58),
             (46, 82), (50, 91), (44, 102), (51, 105), (67, 84), (57, 98), (62, 101))
MK_CARGA = ((42, 34), (47, 45), (37, 56), (47, 52), (40, 67), (48, 55), (53, 62), (55, 53),
            (46, 81), (58, 89), (46, 102), (52, 105), (62, 61), (66, 79), (73, 82))
MK = ((32, 35), (37, 46), (33, 56), (40, 56), (36, 65), (44, 61), (50, 62), (49, 57),
      (45, 78), (59, 89), (46, 102), (52, 105), (68, 73), (90, 72), (96, 67))
MK_VOLTA = ((44, 35), (51, 47), (39, 56), (50, 57), (40, 70), (53, 62), (59, 67), (61, 59),
            (43, 80), (56, 90), (47, 102), (53, 105), (65, 70), (64, 86), (69, 90))
HK_APOIO = ((59, 35), (65, 49), (48, 58), (67, 55), (46, 79), (48, 104), (78, 61), (69, 62),
            (62, 73), (62, 80), (63, 96), (68, 100), (94, 77), (96, 87), (104, 92))
HK = ((46, 41), (52, 55), (34, 62), (56, 58), (27, 79), (27, 104), (67, 63), (54, 68),
      (52, 76), (45, 83), (45, 95), (50, 99), (79, 85), (113, 93), (120, 95))
EM_PE = ((56, 8), (61, 20), (49, 30), (62, 30), (49, 42), (61, 32), (66, 38), (70, 34),
         (57, 61), (46, 82), (41, 101), (48, 105), (65, 80), (65, 99), (74, 102))
SOCO_CARGA = ((66, 12), (72, 24), (55, 30), (72, 33), (65, 45), (75, 36), (43, 27), (51, 29),
              (61, 63), (50, 88), (40, 101), (49, 105), (76, 79), (76, 98), (85, 102))
SOCO_FORTE = ((72, 12), (76, 22), (65, 33), (75, 29), (64, 44), (70, 34), (90, 28), (103, 30),
              (65, 63), (52, 88), (40, 102), (48, 105), (80, 80), (79, 98), (90, 102))
BAIXO_CARGA = ((48, 10), (53, 21), (42, 31), (54, 31), (43, 40), (52, 33), (58, 39), (60, 32),
               (49, 59), (47, 81), (42, 101), (50, 105), (72, 61), (69, 81), (74, 89))
BAIXO = ((46, 12), (51, 22), (38, 33), (52, 33), (40, 43), (52, 36), (57, 45), (59, 36),
         (46, 62), (46, 83), (42, 101), (48, 105), (64, 75), (84, 89), (93, 85))
MEDIO_CARGA = ((31, 11), (36, 22), (27, 32), (38, 30), (28, 45), (35, 37), (45, 38), (45, 29),
               (45, 58), (44, 79), (42, 101), (50, 105), (64, 44), (59, 66), (63, 74))
MEDIO = ((29, 12), (34, 23), (24, 35), (37, 32), (27, 45), (35, 39), (45, 39), (43, 30),
         (45, 59), (44, 80), (42, 101), (50, 105), (67, 43), (88, 41), (97, 38))
ALTO_CARGA = ((39, 11), (45, 22), (33, 32), (44, 30), (34, 44), (46, 33), (54, 37), (54, 28),
              (48, 59), (44, 79), (42, 101), (50, 105), (65, 37), (62, 60), (66, 69))
ALTO = ((31, 14), (36, 26), (25, 39), (39, 35), (25, 49), (36, 45), (45, 43), (45, 32),
        (45, 59), (44, 81), (42, 101), (48, 105), (62, 39), (82, 22), (88, 16))
NO_AR = ((70, 29), (74, 42), (59, 50), (72, 48), (59, 66), (70, 53), (78, 61), (80, 54),
         (58, 77), (65, 87), (55, 99), (55, 105), (82, 85), (70, 98), (68, 103))
AR_SOCO = ((70, 25), (75, 37), (61, 46), (74, 43), (57, 62), (64, 53), (91, 43), (111, 41),
           (62, 73), (53, 81), (56, 88), (57, 93), (78, 86), (95, 98), (100, 105))
AR_CARGA = ((62, 32), (68, 45), (51, 52), (64, 51), (53, 64), (63, 54), (73, 62), (74, 53),
            (57, 80), (62, 88), (58, 100), (59, 105), (80, 64), (75, 87), (76, 94))
AR_BAIXO = ((56, 32), (62, 44), (44, 53), (57, 51), (45, 68), (58, 58), (68, 64), (70, 55),
            (49, 79), (69, 88), (56, 97), (55, 105), (78, 69), (99, 58), (104, 49))
AR_MEDIO = ((50, 37), (56, 49), (41, 56), (53, 53), (44, 66), (53, 62), (69, 54), (88, 52),
            (53, 81), (60, 88), (60, 98), (61, 105), (80, 66), (106, 58), (118, 56))
AR_ROTACAO = ((61, 37), (66, 48), (52, 54), (65, 55), (45, 66), (52, 70), (78, 62), (89, 63),
              (63, 79), (55, 86), (70, 99), (69, 105), (74, 80), (62, 92), (72, 96))
AR_ALTO = ((50, 37), (55, 47), (45, 56), (57, 54), (34, 69), (39, 71), (67, 57), (84, 59),
           (55, 77), (59, 88), (64, 98), (62, 105), (75, 70), (104, 64), (117, 62))

# Cada chave liga o tick de destino a uma pose existente. A primeira extensão
# continua no mesmo tick ativo e os golpes baixos regressam à guarda sustentada.
CHAVES = {
    "crouch_lp": ((0, 0, GUARDA), (8, 8, LP), (10, 8, LP), (19, 0, GUARDA)),
    "crouch_mp": ((0, 0, GUARDA), (10, 10, MP), (13, 13, MP_VOLTA), (24, 0, GUARDA)),
    "crouch_hp": ((0, 0, GUARDA), (7, 12, HP_CARGA), (14, 14, HP), (18, 14, HP),
                  (28, 12, HP_CARGA), (38, 0, GUARDA)),
    "crouch_lk": ((0, 0, GUARDA), (5, 6, LK_CARGA), (9, 9, LK), (10, 9, LK),
                  (16, 6, LK_CARGA), (20, 0, GUARDA)),
    "crouch_mk": ((0, 0, GUARDA), (3, 2, MK_GUARDA), (7, 5, MK_CARGA), (11, 11, MK),
                  (14, 11, MK), (20, 16, MK_VOLTA), (24, 2, MK_GUARDA), (27, 0, GUARDA)),
    "crouch_hk": ((0, 0, GUARDA), (8, 9, HK_APOIO), (16, 16, HK), (21, 16, HK),
                  (31, 9, HK_APOIO), (44, 0, GUARDA)),
    "hp": ((0, 0, EM_PE), (9, 10, SOCO_CARGA), (16, 16, SOCO_FORTE), (20, 16, SOCO_FORTE),
           (44, 0, EM_PE)),
    "lk": ((0, 0, EM_PE), (5, 5, BAIXO_CARGA), (9, 9, BAIXO), (11, 9, BAIXO),
           (16, 5, BAIXO_CARGA), (21, 0, EM_PE)),
    "mk": ((0, 0, EM_PE), (7, 7, MEDIO_CARGA), (11, 11, MEDIO), (14, 11, MEDIO),
           (19, 7, MEDIO_CARGA), (27, 0, EM_PE)),
    "hk": ((0, 0, EM_PE), (10, 10, ALTO_CARGA), (17, 17, ALTO), (22, 17, ALTO),
           (30, 10, ALTO_CARGA), (44, 0, EM_PE)),
    "air_hp": ((0, 0, NO_AR), (14, 14, AR_SOCO), (18, 14, AR_SOCO), (32, 0, NO_AR)),
    "air_lk": ((0, 0, NO_AR), (5, 5, AR_CARGA), (9, 9, AR_BAIXO), (11, 9, AR_BAIXO),
               (16, 5, AR_CARGA), (20, 0, NO_AR)),
    "air_mk": ((0, 0, NO_AR), (6, 6, AR_CARGA), (11, 11, AR_MEDIO), (14, 11, AR_MEDIO),
               (21, 6, AR_CARGA), (27, 0, NO_AR)),
    "air_hk": ((0, 0, NO_AR), (6, 6, AR_ROTACAO), (16, 16, AR_ALTO), (21, 16, AR_ALTO),
               (30, 6, AR_ROTACAO), (37, 0, NO_AR)),
}

# Limites fixos da imagem mantêm a deformação local aos pontos do corpo.
MARGEM = np.array([(x, y) for x in (0, 64, 127) for y in (0, 40, 76, 111)
                   if x in (0, 127) or y in (0, 111)], np.float32)
GRELHA = np.stack(np.meshgrid(np.arange(128), np.arange(112)), axis=-1).astype(np.float32)


def ler_poses(pasta, layout, acao):
    x, y, w, h, total, densidade = layout[acao]
    if densidade != DENSIDADE:
        raise ValueError(f"Densidade inesperada: {acao}")
    w, h = w * densidade // 4, h * densidade // 4
    with Image.open(pasta / f"{acao}.png") as atlas:
        for i in range(total):
            sx, sy = i % COLUMNS * w, i // COLUMNS * h
            pose = Image.new("RGBA", QUADRO)
            pose.paste(atlas.crop((sx, sy, sx + w, sy + h)), (x * densidade // 4, y * densidade // 4))
            yield pose


def radial(diferenca):
    quadrado = np.sum(diferenca ** 2, axis=-1)
    return quadrado * np.log(np.maximum(quadrado, 1e-8))


def deformar(originais, destino, fontes):
    """Calcula os dois mapas inversos a partir dos mesmos pontos de destino."""
    pontos = np.vstack((destino, MARGEM)) / 128
    valores = np.hstack([np.vstack((fonte, MARGEM)) for fonte in fontes]) / 128
    parte_afim = np.column_stack((np.ones(len(pontos)), pontos))
    radial_chaves = radial(pontos[:, None] - pontos[None, :])
    radial_chaves += np.eye(len(pontos)) * .0001
    sistema = np.block([[radial_chaves, parte_afim], [parte_afim.T, np.zeros((3, 3))]])
    pesos = np.linalg.solve(sistema, np.vstack((valores, np.zeros((3, 4)))))
    grelha = GRELHA.reshape((-1, 2)) / 128
    coluna = np.column_stack((radial(grelha[:, None] - pontos[None, :]), np.ones(len(grelha)), grelha))
    mapas = (coluna @ pesos).reshape((112, 128, 4)).astype(np.float32)
    warped = []
    for i, original in enumerate(originais):
        mapa = cv2.resize(mapas[:, :, 2*i:2*i+2], QUADRO, interpolation=cv2.INTER_LINEAR)
        # A grelha de controlo define coordenadas dos centros de cada unidade.
        mapa = mapa * (128 * DENSIDADE) + (DENSIDADE - 1) / 2
        warped.append(cv2.remap(original, mapa, None, cv2.INTER_LINEAR, borderMode=cv2.BORDER_CONSTANT))
    return warped


def premultiplicar(pose):
    rgba = np.asarray(pose, dtype=np.float32) / 255
    rgba[:, :, :3] *= rgba[:, :, 3:4]
    return rgba


def distancia_contorno(imagem):
    mascara = (imagem[:, :, 3] >= .5).astype(np.uint8)
    dentro = cv2.distanceTransform(mascara, cv2.DIST_L2, 3)
    fora = cv2.distanceTransform(1 - mascara, cv2.DIST_L2, 3)
    return dentro - fora


def misturar(a, b, progresso):
    """Interpola um único contorno, inclusive quando um membro passa à frente de outro."""
    contorno = distancia_contorno(a) * (1 - progresso) + distancia_contorno(b) * progresso
    mistura = a + (b - a) * progresso
    mistura[:, :, :3] /= np.maximum(mistura[:, :, 3:4], 1 / 255)
    mistura[:, :, 3] = np.clip(contorno * .65 + .5, 0, 1)
    _, rotulos, componentes, _ = cv2.connectedComponentsWithStats(np.uint8(mistura[:, :, 3] >= .5))
    pequenos = np.flatnonzero(componentes[1:, cv2.CC_STAT_AREA] < 40) + 1
    if pequenos.size:
        mistura[np.isin(rotulos, pequenos)] = 0
    return Image.fromarray(np.round(np.clip(mistura, 0, 1) * 255).astype(np.uint8))


def reconstruir(poses, chaves):
    for (inicio, fonte_a, pontos_a), (fim, fonte_b, pontos_b) in zip(chaves, chaves[1:]):
        a, b = np.array(pontos_a, np.float32), np.array(pontos_b, np.float32)
        yield poses[fonte_a], a
        texturas = [premultiplicar(poses[fonte]) for fonte in (fonte_a, fonte_b)]
        for tick in range(inicio + 1, fim):
            t = (tick - inicio) / (fim - inicio)
            t = t * t * (3 - 2 * t)
            pontos = a + (b - a) * t
            if fonte_a == fonte_b:
                yield poses[fonte_a], pontos
            else:
                yield misturar(*deformar(texturas, pontos, (a, b)), t), pontos
    _, ultima, pontos = chaves[-1]
    yield poses[ultima], np.array(pontos, np.float32)


def empacotar(acao, poses, destino):
    caixas = [pose.getbbox() for pose in poses]
    margem = DENSIDADE
    x = max(0, min(c[0] for c in caixas) - margem) // DENSIDADE
    y = max(0, min(c[1] for c in caixas) - margem) // DENSIDADE
    direita = (min(QUADRO[0], max(c[2] for c in caixas) + margem) + DENSIDADE - 1) // DENSIDADE
    fundo = (min(QUADRO[1], max(c[3] for c in caixas) + margem) + DENSIDADE - 1) // DENSIDADE
    w, h = (direita - x) * DENSIDADE, (fundo - y) * DENSIDADE
    atlas = Image.new("RGBA", (COLUMNS * w, ((len(poses) + COLUMNS - 1) // COLUMNS) * h))
    for i, pose in enumerate(poses):
        tile = pose.crop((x * DENSIDADE, y * DENSIDADE, direita * DENSIDADE, fundo * DENSIDADE))
        atlas.paste(tile, (i % COLUMNS * w, i // COLUMNS * h))
    atlas.save(destino / f"{acao}.png", compress_level=4)
    return (x * 4, y * 4, (direita - x) * 4, (fundo - y) * 4, len(poses), DENSIDADE), atlas.getchannel("A")


def preparar(acao, linhas, origem, layout, destino, chaves):
    originais = list(ler_poses(origem, layout, acao))
    poses, pontos = zip(*reconstruir(originais, chaves), strict=True)
    if len(poses) != len(originais):
        raise ValueError(f"Duração do golpe alterada: {acao}")
    grelha, alpha = empacotar(acao, poses, destino)
    resultado = []
    *_, (w, h) = CONTACTS[acao]
    for tick, marcas in enumerate(pontos):
        mascara = mascara_jogo(alpha, grelha, tick)
        prefixo = [acao.upper(), tick + 1, 1]
        resultado.extend([*prefixo, *caixa] for caixa in hurtboxes(mascara))
        for linha in linhas[tick]:
            if linha[3] == "PUSH":
                resultado.append(linha)
            if linha[3] == "HIT":
                marca = marcas[7 if acao.endswith("p") else 14]
                ponto = snap_contact(mascara, (round(float(marca[0])) - 32, round(float(marca[1]))))
                geometria = superficie_de_impacto(mascara, ponto, (max(8, w - 4), max(7, h - 3)))
                resultado.append([*linha[:5], *geometria, *linha[9:]])
    return acao, grelha, resultado


def suavizar(origem, destino, pack=SINTRA, movimentos=CHAVES):
    atlas_origem = origem / "poses-diretas" / pack
    atlas_destino = destino / "poses-diretas" / pack
    atlas_destino.mkdir(parents=True, exist_ok=True)
    (destino / pack).mkdir(exist_ok=True)
    layout = read_layout(atlas_origem)
    dados = {acao: {} for acao in movimentos}
    with (origem / pack / "combate-hd.csv").open(encoding="utf-8") as ficheiro:
        originais = list(csv.reader(ficheiro, delimiter=";"))
        for linha in originais:
            if not linha:
                continue
            acao = linha[0].lower()
            if acao in dados:
                dados[acao].setdefault(int(linha[1]) - 1, []).append(linha)
    with ThreadPoolExecutor(max_workers=3) as executor:
        acoes = list(executor.map(
            lambda acao: preparar(acao, dados[acao], atlas_origem, layout, atlas_destino, movimentos[acao]),
            movimentos))
    layout.update({acao: grelha for acao, grelha, _ in acoes})
    with (atlas_destino / "atlas.csv").open("w", encoding="utf-8", newline="") as ficheiro:
        ficheiro.write("# ação;x;y;largura;altura[;fotogramas;densidade]\n")
        csv.writer(ficheiro, delimiter=";", lineterminator="\n").writerows(
            (acao, *grelha) for acao, grelha in layout.items())
    with (destino / pack / "combate-hd.csv").open("w", encoding="utf-8", newline="") as ficheiro:
        escritor = csv.writer(ficheiro, delimiter=";", lineterminator="\n")
        novas = {acao: linhas for acao, _, linhas in acoes}
        for linha in originais:
            acao = linha[0].lower() if linha else ""
            if acao not in dados:
                escritor.writerow(linha)
            elif acao in novas:
                escritor.writerows(novas.pop(acao))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destino", type=Path)
    parser.add_argument("--origem", type=Path, default=PACKS)
    args = parser.parse_args()
    if args.destino.resolve() == args.origem.resolve():
        parser.error("A origem e o destino têm de ser diferentes.")
    cv2.setNumThreads(1)
    suavizar(args.origem, args.destino)
