"""Remonta os 25 ataques do lutador escolhido com um fotograma por tick de 60 Hz."""

import argparse
import csv
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

from afinar_normais_hd import empacotar, ler_atlas, limpar_transicao, mascara_jogo
from ajustar_caixas_hd import PACKS, hurtboxes, read_layout
from compilar_animacoes_hd import SIZE, bounds, silhouette
from preparar_ataques_30 import ATTACKS, inbetweens

LUTADORES = ("fighter_01_hd", "fighter_02_hd")


def animacao_em_ticks(originais, dados, direto):
    """Reutiliza a pose de contacto que o jogo mostrava no início de cada caixa ativa."""
    poses, bases, caixas = [], [], []
    for i, linhas in enumerate(dados):
        duracao = int(linhas[0][2])
        inicio = i * len(originais) // len(dados)
        fim = (i + 1) * len(originais) // len(dados)
        ativo = any(linha[3] == "HIT" for linha in linhas)
        for t in range(duracao):
            indice = inicio if direto or ativo else inicio + t * (fim - inicio) // duracao
            poses.append(originais[indice])
            bases.append(originais[inicio])
            caixas.append(linhas)
    return poses, bases, caixas


def mascara(pose):
    return np.asarray(pose.getchannel("A").resize((128, 112), Image.Resampling.BOX)) >= 128


def saltos(poses):
    mascaras = list(map(mascara, poses))
    return [1 - np.count_nonzero(a & b) / np.count_nonzero(a | b)
            for a, b in zip(mascaras, mascaras[1:])]


def transicao(a, b, intervalo, no_chao):
    caixa = bounds((a, b), margin=24)
    recortes = [pose.crop(caixa) for pose in (a, b)]
    areas = [np.count_nonzero(silhouette(pose)) for pose in recortes]
    fundo_a, fundo_b = a.getbbox()[3], b.getbbox()[3]
    resultado = []
    for i, recorte in enumerate(inbetweens(*recortes, intervalo, baseline=None), 1):
        recorte = limpar_transicao(recorte, areas)
        if recorte is None:
            return []
        y = caixa[1]
        if no_chao:
            fundo = (fundo_a * (intervalo - i) + fundo_b * i) / intervalo
            y = round(fundo) - recorte.getbbox()[3]
        pose = Image.new("RGBA", SIZE)
        pose.paste(recorte, (caixa[0], y))
        resultado.append(pose)
    return resultado


def aceitar(poses, inicio, fim, no_chao):
    anteriores = saltos(poses[inicio:fim + 1])
    if max(anteriores) < .035:
        return False
    novas = transicao(poses[inicio], poses[fim], fim - inicio, no_chao)
    if not novas:
        return False
    seguintes = saltos([poses[inicio], *novas, poses[fim]])
    if max(seguintes) >= max(anteriores) - .008:
        return False
    poses[inicio + 1:fim] = novas
    return True


def suavizar(poses, caixas, no_chao):
    # Bloqueia os próprios fotogramas de contacto, incluindo os dois contactos
    # do Axe Kick, bem como a primeira e última pose do ataque.
    fixas = {0, len(poses) - 1}
    fixas.update(i for i, linhas in enumerate(caixas) if any(linha[3] == "HIT" for linha in linhas))
    alteradas = 0
    limites = sorted(fixas)
    for inicio, fim in zip(limites, limites[1:]):
        # Espalha a mudança por poses retidas. Conserva uma pose-chave em
        # cada extremidade mesmo quando a retenção abrange vários ticks.
        cursor = inicio
        while cursor + 2 <= fim:
            mover = cursor + 1
            while mover < fim and poses[cursor] == poses[mover]:
                mover += 1
            if mover > cursor + 1:
                anterior = max(cursor, mover - 5)
                if aceitar(poses, anterior, mover, no_chao):
                    alteradas += mover - anterior - 1
            cursor = mover
        # Reconstrói poses intermédias nos cortes que continuam mais bruscos.
        intensidades = saltos(poses[inicio:fim + 1])
        centros = sorted(range(inicio + 1, fim), key=lambda i:
                         -max(intensidades[i - inicio - 1:i - inicio + 1]))
        for centro in centros:
            if aceitar(poses, centro - 1, centro + 1, no_chao):
                alteradas += 1
    return alteradas


def recuperar_rotacao(poses, caixas):
    # A fonte do Whirlwind acaba de costas, num só pé. Reaproveita a rotação
    # da preparação para completar o apoio e voltar à guarda dentro da recuperação.
    inicio = max(i for i, linhas in enumerate(caixas) if any(linha[3] == "HIT" for linha in linhas)) + 1
    fim = len(poses) - 1
    guarda = poses[0]
    chaves = ((inicio, poses[inicio]), (inicio + 3, poses[inicio + 3]),
              (fim - 11, poses[11]), (fim - 6, poses[8]), (fim, guarda))
    for (a, primeira), (b, segunda) in zip(chaves, chaves[1:]):
        poses[a], poses[b] = primeira, segunda
        medias = transicao(primeira, segunda, b - a, True)
        if not medias:
            medias = [primeira if t * 2 < b - a else segunda for t in range(1, b - a)]
        poses[a + 1:b] = medias


def preparar(acao, origem, destino, layout, dados):
    originais = ler_atlas(origem, layout, acao)
    poses, bases, caixas = animacao_em_ticks(originais, dados, len(layout[acao]) == 6)
    if origem.name == "fighter_01_hd" and acao == "whirlwind_kick" and saltos([poses[0], poses[-1]])[0] > .25:
        recuperar_rotacao(poses, caixas)
    refeitas = suavizar(poses, caixas, not acao.startswith("air_"))
    grelha, alpha = empacotar(acao, poses, destino)
    linhas = []
    for i, (pose, base, caixas_originais) in enumerate(zip(poses, bases, caixas, strict=True)):
        prefixo = (acao.upper(), i + 1, 1)
        if pose == base:
            linhas.extend((*prefixo, *linha[3:]) for linha in caixas_originais)
        else:
            linhas.extend((*prefixo, *caixa) for caixa in hurtboxes(mascara_jogo(alpha, grelha, i)))
            linhas.extend((*prefixo, *linha[3:]) for linha in caixas_originais if linha[3] != "HURT")
    print(f"{acao}: {len(poses)} ticks, {len({pose.tobytes() for pose in poses})} poses distintas, "
          f"{refeitas} transições aceites", flush=True)
    return acao, grelha, linhas


def gerar(recursos, destino, lutador, workers):
    atlas = recursos / "poses-diretas" / lutador
    pasta = destino / "poses-diretas" / lutador
    pasta.mkdir(parents=True, exist_ok=True)
    layout = read_layout(atlas)
    separadas = {acao: {} for acao in ATTACKS}
    with (recursos / lutador / "combate-hd.csv").open(encoding="utf-8", newline="") as stream:
        originais = list(csv.reader(stream, delimiter=";"))
    for linha in originais:
        if linha and (acao := linha[0].lower()) in separadas:
            separadas[acao].setdefault(int(linha[1]), []).append(linha)
    with ThreadPoolExecutor(max_workers=workers) as executor:
        resultados = dict((acao, (grelha, linhas)) for acao, grelha, linhas in executor.map(
            lambda acao: preparar(acao, atlas, pasta, layout, list(separadas[acao].values())), ATTACKS))
    with (pasta / "atlas.csv").open("w", encoding="utf-8", newline="") as stream:
        stream.write("# ação;x;y;largura;altura[;fotogramas;densidade]\n")
        csv.writer(stream, delimiter=";", lineterminator="\n").writerows(
            (acao, *(resultados[acao][0] if acao in resultados else grelha)) for acao, grelha in layout.items())
    pasta_dados = destino / lutador
    pasta_dados.mkdir(exist_ok=True)
    with (pasta_dados / "combate-hd.csv").open("w", encoding="utf-8", newline="") as stream:
        escritor = csv.writer(stream, delimiter=";", lineterminator="\n")
        pendentes = set(resultados)
        for linha in originais:
            acao = linha[0].lower() if linha else ""
            if acao in pendentes:
                escritor.writerows(resultados[acao][1])
                pendentes.remove(acao)
            elif acao not in resultados:
                escritor.writerow(linha)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destino", type=Path)
    parser.add_argument("--origem", type=Path, default=PACKS)
    parser.add_argument("--lutador", choices=LUTADORES, default=LUTADORES[0])
    parser.add_argument("--workers", type=int, default=4)
    args = parser.parse_args()
    if args.destino.resolve() == args.origem.resolve():
        parser.error("A origem e o destino têm de ser diferentes.")
    cv2.setNumThreads(1)
    gerar(args.origem, args.destino, args.lutador, args.workers)
