package pt.aepombal.tpi.ruinas.modelo;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;

/** Verifica os dados reais e os PNGs que o jogo carrega, sem abrir uma janela. */
public final class AnimacoesTeste {
    public static void main(String[] args) throws Exception {
        var animacoes = new RepositorioFrames().carregar(Path.of("dados", "frames.csv"));
        for (var personagem : Personagem.values()) {
            var poses = RepositorioFrames.poses(personagem);
            var combate = RepositorioFrames.combate(personagem);
            verificarTemposHd(combate);
            for (var acao : AcaoCombate.values()) {
                var sequencia = poses.get(acao);
                int quantidade = sequencia.frames().size();
                for (int i = 0; i < quantidade; i++) {
                    String caminho = personagem.caminhoPose(acao, i);
                    try (var ficheiro = AnimacoesTeste.class.getResourceAsStream(caminho)) {
                        verificar(ficheiro != null, "Falta PNG: " + caminho);
                        var imagem = ImageIO.read(ficheiro);
                        verificar(imagem != null && imagem.getWidth() == 512 && imagem.getHeight() == 448,
                                "Dimensões inválidas: " + caminho);
                        verificar(imagem.getColorModel().hasAlpha(), "Falta transparência: " + caminho);
                    }
                    var pose = sequencia.frame(i);
                    verificar(!pose.caixasDoTipo(TipoCaixa.HURT).isEmpty() &&
                            !pose.caixasDoTipo(TipoCaixa.PUSH).isEmpty(), "Pose sem caixas de corpo: " + caminho);
                }
                verificar(AnimacoesTeste.class.getResource(personagem.caminhoPose(acao, quantidade)) == null,
                        "Pose sem dados de combate: " + personagem + "/" + acao);
                if (acao.eAtaque()) {
                    verificar(sequencia.frames().stream().anyMatch(FrameCombate::temHitbox),
                            "Ataque sem contacto: " + personagem + "/" + acao);
                    verificar(!sequencia.frame(0).temHitbox() && !sequencia.frame(quantidade - 1).temHitbox(),
                            "Falta preparação ou recuperação: " + personagem + "/" + acao);
                }
                for (var frame : combate.get(acao).frames()) {
                    if (acao.eNormal()) {
                        verificar(frame.duracaoFrames() == 1, "Normal sem uma pose por tick: " + acao);
                        var ofensivas = frame.caixasDoTipo(TipoCaixa.HIT);
                        if (!ofensivas.isEmpty()) {
                            verificar(ofensivas.size() >= 3, "Falta segmentar o membro atacante: " + acao);
                        }
                        for (var ataque : ofensivas) {
                            verificar(ataque.dano() == danoHd(acao), "Dano HD incorreto: " + acao);
                            var ponta = ofensivas.getFirst();
                            verificar(ataque.identificador().equals(ponta.identificador())
                                            && ataque.hitStun() == ponta.hitStun()
                                            && ataque.blockStun() == ponta.blockStun(),
                                    "As caixas do membro devem pertencer ao mesmo impacto: " + acao);
                            verificar(ataque == ponta || Math.min(ataque.caixa().largura(),
                                            ataque.caixa().altura()) <= 8,
                                    "Segmento de impacto demasiado largo: " + acao);
                        }
                        if (acao.eAgachado()) {
                            verificar(alturaCorpo(frame) <= 77, "Golpe agachado levanta o corpo: " + acao);
                        }
                    }
                    var corpo = frame.caixasDoTipo(TipoCaixa.HURT);
                    verificar(corpo.size() >= 4,
                            "Hurtboxes pouco detalhadas: " + personagem + "/" + acao);
                    verificar(!frame.caixasDoTipo(TipoCaixa.PUSH).isEmpty(),
                            "Frame sem pushbox: " + personagem + "/" + acao);
                    for (var zona : corpo) {
                        var caixa = zona.caixa();
                        verificar(caixa.x() >= -32 && caixa.y() >= 0
                                        && caixa.x() + caixa.largura() <= 96
                                        && caixa.y() + caixa.altura() <= 112,
                                "Hurtbox fora do frame: " + personagem + "/" + acao + " / " + caixa);
                    }
                }
            }
            var idle = combate.get(AcaoCombate.IDLE).frames().getLast();
            var agachado = combate.get(AcaoCombate.CROUCH).frames().getLast();
            verificar(alturaCorpo(agachado) <= alturaCorpo(idle) * 0.85,
                    "Agachamento demasiado alto: " + personagem);
            var guardaBaixa = combate.get(AcaoCombate.LOW_BLOCK).frames().getLast();
            verificar(alturaCorpo(guardaBaixa) <= 77, "Guarda baixa termina de pé: " + personagem);
        }
        for (var acao : AcaoCombate.values()) {
            if (!(acao == AcaoCombate.LP || acao == AcaoCombate.MP || acao == AcaoCombate.LK
                    || acao == AcaoCombate.MK || acao.name().startsWith("CROUCH_"))) continue;
            var frames = animacoes.get(acao).frames();
            verificar(frames.size() == 6, "São necessários seis frames: " + acao);
            for (int i = 0; i < frames.size(); i++) {
                verificar(!frames.get(i).caixasDoTipo(TipoCaixa.HIT).isEmpty() == (i == 3),
                        "Hitbox fora do impacto: " + acao + " / " + (i + 1));
            }
        }
        verificar(animacoes.get(AcaoCombate.HP).frames().size() == 14, "HP alterado");
        verificar(animacoes.get(AcaoCombate.HK).frames().size() == 12, "HK alterado");
        verificar(AcaoCombate.MP.selecionarAtaque(true, -1) == AcaoCombate.CROUCH_MP,
                "Baixo + trás + MP deve selecionar o golpe agachado");
        verificar(AcaoCombate.MP.selecionarAtaque(false, -1) == AcaoCombate.MP,
                "Trás + MP deve manter o golpe em pé");
        verificar(AcaoCombate.MP.selecionarAtaque(true, false) == AcaoCombate.CROUCH_MP,
                "Baixo + MP sem trás deve manter o golpe normal");
        verificar(AcaoCombate.MP.selecionarAtaque(false, false) == AcaoCombate.MP,
                "MP neutro deve manter o golpe normal");
        for (var anti : new AcaoCombate[]{AcaoCombate.ANTI_AIR_MP, AcaoCombate.ANTI_AIR_CROUCH_MP}) {
            var frames = animacoes.get(anti).frames();
            verificar(frames.size() == 6, "Anti-air precisa de seis fases");
            try (var extra = AnimacoesTeste.class.getResourceAsStream(anti.caminhoFrame(7))) {
                verificar(extra == null, "O carregamento de sprites deve terminar após seis fases");
            }
            var alvoNoAr = new Caixa(18, -55, 29, 70);
            for (int i = 0; i < frames.size(); i++) {
                verificar(!frames.get(i).caixasDoTipo(TipoCaixa.HIT).isEmpty() == (i == 3),
                        "Anti-air não pode acertar durante arranque/recuperação");
            }
            var hit = frames.get(3).caixasDoTipo(TipoCaixa.HIT).getFirst().caixa();
            verificar(hit.interceta(alvoNoAr), "Anti-air deve alcançar o adversário acima");
            verificar(hit.espelhada(64).interceta(alvoNoAr.espelhada(64)),
                    "Anti-air deve funcionar virado para a esquerda");
        }
        verificar(pt.aepombal.tpi.ruinas.componentes.ComponenteLutador.VIDA_MAXIMA == 10_000,
                "A vida máxima deve ser 10 000");
        // Danos base dos normais do Ryu (SF6), sem counter ou redução de combo.
        for (var acao : AcaoCombate.values()) {
            if (!acao.eAtaque()) continue;
            int danoEsperado = switch (acao) {
                case LP, LK, CROUCH_LP, AIR_LP, AIR_LK -> 300;
                case MP, CROUCH_MP, ANTI_AIR_MP, ANTI_AIR_CROUCH_MP, COLLARBONE_BREAKER -> 600;
                case MK, AIR_MP -> 700;
                case HP, CROUCH_HP, AIR_HP, AIR_HK, SOLAR_PLEXUS, SHORT_UPPERCUT, WHIRLWIND_KICK -> 800;
                case HK, CROUCH_HK -> 900;
                case CROUCH_LK -> 200;
                case CROUCH_MK, AIR_MK -> 500;
                case AXE_KICK -> 400;
                default -> throw new AssertionError("Ataque inválido: " + acao);
            };
            var hitboxes = animacoes.get(acao).frames().stream()
                    .flatMap(frame -> frame.caixasDoTipo(TipoCaixa.HIT).stream()).toList();
            verificar(!hitboxes.isEmpty(), "Ataque sem impacto: " + acao);
            for (var hitbox : hitboxes) {
                verificar(hitbox.dano() == danoEsperado,
                        "Dano excessivo ou inconsistente: " + acao + " / " + hitbox.dano());
            }
        }
        verificar(animacoes.get(AcaoCombate.LP).frames().stream().mapToInt(FrameCombate::duracaoFrames).sum() == 13,
                "Duração LP alterada");
        verificar(animacoes.get(AcaoCombate.MK).frames().stream().mapToInt(FrameCombate::duracaoFrames).sum() == 29,
                "Duração MK alterada");
        for (var base : new AcaoCombate[]{AcaoCombate.LP, AcaoCombate.MP, AcaoCombate.HP,
                AcaoCombate.LK, AcaoCombate.MK, AcaoCombate.HK}) {
            var baixo = base.agachado();
            verificar(baixo != base && baixo.eAtaque() && baixo.nivelForca() == base.nivelForca(),
                    "Variante agachada inválida: " + base);
            verificar(RegraDefesa.bloqueia(AcaoCombate.LOW_BLOCK, baixo, true, true, true, true),
                    "Guarda baixa deve defender " + baixo);
            verificar(!RegraDefesa.bloqueia(AcaoCombate.CROUCH, baixo, false, true, true, true),
                    "Agachar sem recuar não deve defender");
            if (baixo.exigeBloqueioBaixo()) {
                verificar(!RegraDefesa.bloqueia(AcaoCombate.BLOCK, baixo, true, false, true, true),
                        "Guarda alta não deve defender " + baixo);
            }
        }
        System.out.println("Animações, recursos, impactos e ataques agachados: OK");
    }

    private static int danoHd(AcaoCombate acao) {
        return switch (acao) {
            case CROUCH_LK -> 120;
            case LP, LK, CROUCH_LP, AIR_LP, AIR_LK -> 180;
            case CROUCH_MK, AIR_MK -> 300;
            case MP, CROUCH_MP -> 360;
            case MK, AIR_MP -> 420;
            case HP, CROUCH_HP, AIR_HP, AIR_HK -> 480;
            case HK, CROUCH_HK -> 540;
            default -> throw new IllegalArgumentException("Normal desconhecido: " + acao);
        };
    }

    private static void verificarTemposHd(Map<AcaoCombate, DefinicaoAnimacao> combate) {
        verificarJanela(combate.get(AcaoCombate.LP), 9, 3, 9);
        verificarJanela(combate.get(AcaoCombate.LK), 10, 3, 10);
        verificarJanela(combate.get(AcaoCombate.MP), 11, 4, 11);
        verificarJanela(combate.get(AcaoCombate.MK), 12, 4, 13);
        verificarJanela(combate.get(AcaoCombate.HP), 17, 5, 24);
        verificarJanela(combate.get(AcaoCombate.HK), 18, 6, 22);
        verificarJanela(combate.get(AcaoCombate.CROUCH_HP), 15, 5, 20);
        verificarJanela(combate.get(AcaoCombate.CROUCH_HK), 17, 6, 23);
        verificarJanela(combate.get(AcaoCombate.AIR_HP), 15, 5, 14);
        verificarJanela(combate.get(AcaoCombate.AIR_HK), 17, 6, 16);
        verificar(framesAtivos(combate.get(AcaoCombate.AXE_KICK)).equals(List.of(10, 11, 12, 13, 14, 20, 21, 22)),
                "Axe Kick deve manter duas janelas de impacto separadas");
    }

    private static void verificarJanela(DefinicaoAnimacao golpe, int arranque, int ativos, int recuperacao) {
        var esperado = IntStream.range(arranque, arranque + ativos).boxed().toList();
        verificar(framesAtivos(golpe).equals(esperado), "Janela HD incorreta: " + golpe.acao());
        int total = golpe.frames().stream().mapToInt(FrameCombate::duracaoFrames).sum();
        verificar(total == arranque - 1 + ativos + recuperacao, "Recuperação HD incorreta: " + golpe.acao());
    }

    private static List<Integer> framesAtivos(DefinicaoAnimacao golpe) {
        List<Integer> ativos = new ArrayList<>();
        int tick = 1;
        for (var pose : golpe.frames()) {
            for (int i = 0; i < pose.duracaoFrames(); i++, tick++) {
                if (pose.temHitbox()) ativos.add(tick);
            }
        }
        return ativos;
    }

    private static void verificar(boolean condicao, String mensagem) {
        if (!condicao) throw new AssertionError(mensagem);
    }

    private static double alturaCorpo(FrameCombate frame) {
        var caixas = frame.caixasDoTipo(TipoCaixa.HURT);
        double topo = caixas.stream().mapToDouble(caixa -> caixa.caixa().y()).min().orElseThrow();
        double fundo = caixas.stream().mapToDouble(caixa -> caixa.caixa().y() + caixa.caixa().altura())
                .max().orElseThrow();
        return fundo - topo;
    }
}
