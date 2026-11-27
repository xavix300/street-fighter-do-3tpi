package pt.aepombal.tpi.ruinas.modelo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

// [IA] Leitura UTF-8 do ficheiro externo que define os dados de hitbox por frame.
/**
 * Lê os dados de combate de um CSV. Alterar este ficheiro muda as caixas,
 * dano e tempos visuais sem recompilar o jogo. Os tempos dos ataques são os de TemposRyu.
 */
public final class RepositorioFrames {

    private static final int COLUNAS = 12;
    private static final double MULTIPLICADOR_DURACAO = 1.5;

    /** Um frame de combate por fotografia HD, com as durações em ticks de 60 Hz. */
    public static Map<AcaoCombate, DefinicaoAnimacao> poses(Personagem personagem) {
        return Recursos.POSES.get(personagem);
    }

    /** O ataque segue o Sintra. As caixas defensivas e de colisão pertencem ao próprio lutador. */
    public static Map<AcaoCombate, DefinicaoAnimacao> combate(Personagem personagem) {
        return Recursos.COMBATE.get(personagem);
    }

    private static final class Recursos {
        private static final Map<Personagem, Map<AcaoCombate, DefinicaoAnimacao>> POSES = carregarTodas();
        private static final Map<Personagem, Map<AcaoCombate, DefinicaoAnimacao>> COMBATE = partilharAtaques();

        private static Map<Personagem, Map<AcaoCombate, DefinicaoAnimacao>> partilharAtaques() {
            var referencia = POSES.get(Personagem.SINTRA);
            var lutadores = new EnumMap<Personagem, Map<AcaoCombate, DefinicaoAnimacao>>(Personagem.class);
            POSES.forEach((personagem, originais) -> {
                if (personagem == Personagem.SINTRA) {
                    lutadores.put(personagem, referencia);
                    return;
                }
                var combate = new EnumMap<AcaoCombate, DefinicaoAnimacao>(AcaoCombate.class);
                originais.forEach((acao, original) -> combate.put(acao, acao.eAtaque()
                        ? combinarAtaque(referencia.get(acao), original) : original));
                lutadores.put(personagem, Map.copyOf(combate));
            });
            return Map.copyOf(lutadores);
        }

        private static DefinicaoAnimacao combinarAtaque(DefinicaoAnimacao ataque, DefinicaoAnimacao original) {
            var plano = original.planoVisualAtaque(original.frames().size());
            List<FrameCombate> frames = new ArrayList<>();
            for (int i = 0; i < ataque.frames().size(); i++) {
                var frame = ataque.frame(i);
                var corpo = original.frame(plano.indice(ataque, i, 0));
                var caixas = new ArrayList<>(corpo.caixas());
                caixas.removeIf(CaixaFrame::eOfensiva);
                caixas.addAll(frame.caixasDoTipo(TipoCaixa.HIT));
                frames.add(new FrameCombate(frame.duracaoFrames(), caixas));
            }
            return new DefinicaoAnimacao(ataque.acao(), frames);
        }

        private static Map<Personagem, Map<AcaoCombate, DefinicaoAnimacao>> carregarTodas() {
            var lutadores = new EnumMap<Personagem, Map<AcaoCombate, DefinicaoAnimacao>>(Personagem.class);
            for (var personagem : Personagem.values()) lutadores.put(personagem, carregarPoses(personagem));
            return Map.copyOf(lutadores);
        }

        private static Map<AcaoCombate, DefinicaoAnimacao> carregarPoses(Personagem personagem) {
            String recurso = personagem.pastaSprites() + "combate.csv";
            try (var stream = RepositorioFrames.class.getResourceAsStream(recurso)) {
                if (stream == null) throw new IllegalStateException("Falta " + recurso);
                var leitor = new RepositorioFrames();
                Map<AcaoCombate, TreeMap<Integer, ConstrutorFrame>> dados = new EnumMap<>(AcaoCombate.class);
                var linhas = new java.io.BufferedReader(new java.io.InputStreamReader(stream, StandardCharsets.UTF_8));
                for (String linha; (linha = linhas.readLine()) != null;) leitor.lerLinha(linha, dados);
                Map<AcaoCombate, DefinicaoAnimacao> resultado = new EnumMap<>(AcaoCombate.class);
                for (var acao : AcaoCombate.values()) {
                    var poses = dados.get(acao);
                    if (poses == null || poses.firstKey() != 1 || poses.lastKey() != poses.size()) {
                        throw new IllegalStateException("Sequência incompleta: " + personagem + "/" + acao);
                    }
                    resultado.put(acao, new DefinicaoAnimacao(acao,
                            poses.values().stream().map(ConstrutorFrame::construir).toList()));
                }
                return Map.copyOf(resultado);
            } catch (IOException | DadosCombateException e) {
                throw new IllegalStateException("Erro ao ler " + recurso, e);
            }
        }
    }

    /** Carrega as animações definidas no caminho indicado. */
    public Map<AcaoCombate, DefinicaoAnimacao> carregar(Path ficheiro)
            throws DadosCombateException {
        try {
            List<String> linhas = Files.readAllLines(ficheiro, StandardCharsets.UTF_8);
            Map<AcaoCombate, TreeMap<Integer, ConstrutorFrame>> porAcao = new EnumMap<>(AcaoCombate.class);
            for (String linha : linhas) {
                lerLinha(linha, porAcao);
            }
            return criarDefinicoes(porAcao);
        } catch (IOException e) {
            throw new DadosCombateException("Não foi possível ler " + ficheiro, e);
        }
    }

    private void lerLinha(String linha, Map<AcaoCombate, TreeMap<Integer, ConstrutorFrame>> porAcao)
            throws DadosCombateException {
        if (linha.isBlank() || linha.strip().startsWith("#")) {
            return;
        }
        String[] dados = linha.split(";", -1);
        if (dados.length != COLUNAS) {
            throw new DadosCombateException("Linha de frames inválida: " + linha);
        }
        try {
            AcaoCombate acao = AcaoCombate.porCodigo(dados[0]);
            int indice = inteiro(dados[1]);
            int duracao = inteiro(dados[2]);
            CaixaFrame caixa = new CaixaFrame(TipoCaixa.valueOf(dados[3].trim()), dados[4].trim(),
                    caixa(dados, 5), inteiro(dados[9]), inteiro(dados[10]), inteiro(dados[11]));
            porAcao.computeIfAbsent(acao, chave -> new TreeMap<>())
                    .computeIfAbsent(indice, chave -> new ConstrutorFrame(duracao))
                    .adicionar(caixa);
        } catch (IllegalArgumentException e) {
            throw new DadosCombateException("Dados de frame inválidos: " + linha, e);
        }
    }

    private Map<AcaoCombate, DefinicaoAnimacao> criarDefinicoes(
            Map<AcaoCombate, TreeMap<Integer, ConstrutorFrame>> porAcao) {
        Map<AcaoCombate, DefinicaoAnimacao> resultado = new EnumMap<>(AcaoCombate.class);
        porAcao.forEach((acao, frames) -> {
            List<FrameCombate> sequencia = frames.values().stream().map(ConstrutorFrame::construir).toList();
            if (acao.eAtaque() && sequencia.size() == 1) {
                FrameCombate pose = sequencia.getFirst();
                List<CaixaFrame> corpo = pose.caixas().stream()
                        .filter(caixa -> caixa.tipo() != TipoCaixa.HIT).toList();
                int arranque = acao.nivelForca() == 1 ? 4 : 6;
                int recuperacao = acao.nivelForca() == 1 ? 8 : 12;
                sequencia = List.of(new FrameCombate(arranque, corpo),
                        new FrameCombate(4, pose.caixas()), new FrameCombate(recuperacao, corpo));
            }
            if (acao.eAtaque()) {
                sequencia = TemposRyu.de(acao).aplicar(acao, sequencia);
            } else if (sequencia.size() > 1) {
                sequencia = sequencia.stream()
                        .map(frame -> new FrameCombate(
                                (int) Math.ceil(frame.duracaoFrames() * MULTIPLICADOR_DURACAO),
                                frame.caixas()))
                        .toList();
            }
            resultado.put(acao, new DefinicaoAnimacao(acao, sequencia));
        });
        NormaisDirecionaisRyu.acrescentar(resultado);
        return Map.copyOf(resultado);
    }

    private Caixa caixa(String[] dados, int inicio) {
        return new Caixa(inteiro(dados[inicio]), inteiro(dados[inicio + 1]),
                inteiro(dados[inicio + 2]), inteiro(dados[inicio + 3]));
    }

    private int inteiro(String texto) {
        return Integer.parseInt(texto.trim());
    }

    /** Acumula todas as caixas que pertencem ao mesmo frame visual. */
    private static final class ConstrutorFrame {
        private final int duracao;
        private final List<CaixaFrame> caixas = new ArrayList<>();

        private ConstrutorFrame(int duracao) {
            this.duracao = duracao;
        }

        private void adicionar(CaixaFrame caixa) {
            caixas.add(caixa);
        }

        private FrameCombate construir() {
            return new FrameCombate(duracao, caixas);
        }
    }
}
