package pt.aepombal.tpi.ruinas;

import com.almasb.fxgl.app.GameApplication;
import com.almasb.fxgl.app.GameSettings;
import com.almasb.fxgl.dsl.FXGL;
import javafx.scene.image.ImageView;
import pt.aepombal.tpi.ruinas.componentes.ComponenteLutador;
import pt.aepombal.tpi.ruinas.componentes.VistaLutador;
import pt.aepombal.tpi.ruinas.logica.GestorCombate;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.LadoLutador;
import pt.aepombal.tpi.ruinas.modelo.Personagem;
import pt.aepombal.tpi.ruinas.modelo.ProgressoCombate;
import pt.aepombal.tpi.ruinas.modelo.RepositorioFrames;
import pt.aepombal.tpi.ruinas.modelo.TipoCaixa;

import java.nio.file.Path;
import java.util.Map;

/** Exercita o mesmo atlas e as mesmas caixas usadas na partida. */
public final class NormaisHdIntegracaoTeste extends GameApplication {
    @Override protected void initSettings(GameSettings settings) {
        settings.setTitle("Teste de normais HD");
        settings.setMainMenuEnabled(false);
    }

    @Override protected void initGameVars(Map<String, Object> vars) {
        new StreetFrameApp().initGameVars(vars);
    }

    @Override protected void initGame() {
        try {
            for (var personagem : Personagem.values()) verificarLutador(personagem);
            verificarNormaisContraAgachado(Personagem.LUTADOR_02, AcaoCombate.HP);
            verificarNormaisContraAgachado(Personagem.SINTRA, AcaoCombate.LP, AcaoCombate.HK);
            System.out.println("Ataques HD na partida: contactos, recuperação e atlas: OK");
            System.exit(0);
        } catch (Exception | AssertionError erro) {
            erro.printStackTrace();
            System.exit(1);
        }
    }

    private void verificarLutador(Personagem personagem) throws Exception {
        VistaLutador.prepararPartida(personagem, personagem);
        var gestor = new GestorCombate(Path.of("target", "normais-hd-test.csv"), new ProgressoCombate(), true);
        var vista = new VistaLutador(LadoLutador.JOGADOR, personagem);
        var vistaAlvo = new VistaLutador(LadoLutador.OPONENTE, personagem);
        var jogador = criar(gestor, vista, LadoLutador.JOGADOR, 300);
        var alvo = criar(gestor, vistaAlvo, LadoLutador.OPONENTE, 700);
        var imagem = (ImageView) vista.getChildren().getLast();
        var combate = RepositorioFrames.combate(personagem);

        jogador.definirBaixo(true);
        repetir(gestor, 15);
        var baixa = imagem.getViewport();
        verificar(baixa != null && jogador.frameAtual() == combate.get(AcaoCombate.CROUCH).frames().getLast(),
                "Crouch sustentado: " + personagem);
        repetir(gestor, 30);
        verificar(baixa.equals(imagem.getViewport()), "Crouch estável: " + personagem);

        if (personagem == Personagem.SINTRA) {
            jogador.atacar(AcaoCombate.AXE_KICK);
            verificar(jogador.acao() == AcaoCombate.CROUCH, "Sintra mantém o conjunto de normais");
        }
        jogador.atacar(AcaoCombate.HP);
        verificar(jogador.acao() == AcaoCombate.CROUCH_HP && imagem.getViewport() != null,
                "Normal agachado no atlas desde a entrada: " + personagem);
        repetir(gestor, 14);
        verificar(jogador.frameAtual() == combate.get(AcaoCombate.CROUCH_HP).frame(14)
                        && jogador.frameAtual().temHitbox(),
                "Imagem de ataque agachado sincronizada com o primeiro contacto possível");
        repetir(gestor, 70);
        verificar(jogador.acao() == AcaoCombate.CROUCH && baixa.equals(imagem.getViewport()),
                "Volta diretamente à postura baixa");

        jogador.definirBaixo(false);
        jogador.moverParaTras();
        jogador.atacar(AcaoCombate.HP);
        var hpRecuo = personagem == Personagem.SINTRA ? AcaoCombate.HP : AcaoCombate.SHORT_UPPERCUT;
        verificar(jogador.acao() == hpRecuo, "Trás + HP seleciona o golpe do personagem");
        jogador.parar();
        repetir(gestor, 75);
        verificarContactoNoMembro(gestor, jogador, alvo, AcaoCombate.LP, 8);
        verificarContactoNoMembro(gestor, jogador, alvo, AcaoCombate.LK, 9);
        if (personagem != Personagem.SINTRA) {
            verificarComandos(gestor, jogador, alvo, imagem, 1);
            verificarComandos(gestor, alvo, jogador, (ImageView) vistaAlvo.getChildren().getLast(), -1);
        }
        verificarBufferDepoisDeFalhar(gestor, jogador, alvo);
    }

    private void verificarNormaisContraAgachado(Personagem personagem, AcaoCombate... ataques) {
        VistaLutador.prepararPartida(personagem, Personagem.LUTADOR_01);
        var gestor = new GestorCombate(Path.of("target", "normais-hd-test.csv"), new ProgressoCombate(), true);
        var jogador = criar(gestor, new VistaLutador(LadoLutador.JOGADOR, personagem), LadoLutador.JOGADOR, 300);
        var alvo = criar(gestor, new VistaLutador(LadoLutador.OPONENTE, Personagem.LUTADOR_01),
                LadoLutador.OPONENTE, 700);
        alvo.definirBaixo(true);
        repetir(gestor, 12);
        for (var ataque : ataques) {
            alvo.getEntity().setX(jogador.getEntity().getX() + 55);
            int vida = alvo.vida();
            jogador.atacar(ataque);
            repetir(gestor, 70);
            verificar(alvo.vida() < vida, personagem + "/" + ataque + " liga de perto contra um lutador agachado");
        }
    }

    private static void verificarBufferDepoisDeFalhar(GestorCombate gestor, ComponenteLutador jogador,
                                                       ComponenteLutador alvo) {
        jogador.getEntity().setPosition(300, ComponenteLutador.CHAO_Y);
        alvo.getEntity().setPosition(700, ComponenteLutador.CHAO_Y);
        jogador.definirDirecao(0, false);
        repetir(gestor, 75);
        jogador.atacar(AcaoCombate.HK);
        int duracao = (int) Math.round(jogador.duracaoSegundos(AcaoCombate.HK) * 60);
        repetir(gestor, duracao + 4);
        verificar(jogador.framesRecuperacaoRestantes() == 3, "Restam quatro ticks de recuperação ao falhar");
        jogador.atacar(AcaoCombate.MP);
        repetir(gestor, 3);
        verificar(jogador.acao() == AcaoCombate.HK, "O buffer respeita toda a recuperação");
        repetir(gestor, 1);
        verificar(jogador.acao() == AcaoCombate.MP, "O buffer executa quando termina a recuperação");
    }

    private record Comando(int direcao, boolean baixo, AcaoCombate botao, AcaoCombate golpe) { }

    private static void verificarComandos(GestorCombate gestor, ComponenteLutador atacante,
                                           ComponenteLutador defensor, ImageView imagem, int frente) {
        var comandos = new Comando[]{
                new Comando(1, false, AcaoCombate.MP, AcaoCombate.COLLARBONE_BREAKER),
                new Comando(1, false, AcaoCombate.HP, AcaoCombate.SOLAR_PLEXUS),
                new Comando(1, false, AcaoCombate.HK, AcaoCombate.WHIRLWIND_KICK),
                new Comando(-1, false, AcaoCombate.HP, AcaoCombate.SHORT_UPPERCUT),
                new Comando(-1, false, AcaoCombate.HK, AcaoCombate.AXE_KICK),
                new Comando(-1, false, AcaoCombate.MP, AcaoCombate.ANTI_AIR_MP),
                new Comando(-1, true, AcaoCombate.MP, AcaoCombate.ANTI_AIR_CROUCH_MP)
        };
        var lado = atacante.lado();
        int x = frente > 0 ? 300 : 700;
        for (var comando : comandos) {
            atacante.getEntity().setPosition(x, ComponenteLutador.CHAO_Y);
            defensor.getEntity().setPosition(x + frente * 400, ComponenteLutador.CHAO_Y);
            repetir(gestor, 75);
            gestor.direcaoHumano(lado, comando.direcao() * frente, comando.baixo());
            gestor.atacarHumano(lado, comando.botao());
            verificar(atacante.acao() == comando.golpe() && imagem.getViewport() != null,
                    "Comando começa no atlas em ambos os lados: " + comando.golpe());
            gestor.direcaoHumano(lado, 0, false);
            int vida = defensor.vida();
            for (int tick = 0; tick < 60 && !atacante.frameAtual().temHitbox(); tick++) {
                repetir(gestor, 1);
            }
            var golpes = atacante.caixasNoMundo(TipoCaixa.HIT);
            verificar(!golpes.isEmpty() && defensor.vida() == vida, "Janela de contacto: " + comando.golpe());
            boolean posicionado = false;
            for (int dy = 0; dy >= -200 && !posicionado; dy -= 2) {
                for (int dx = 40; dx <= 200 && !posicionado; dx++) {
                    defensor.getEntity().setPosition(atacante.getEntity().getX() + frente * dx,
                            ComponenteLutador.CHAO_Y + dy);
                    var corpo = defensor.caixasNoMundo(TipoCaixa.HURT);
                    posicionado = golpes.stream().anyMatch(golpe ->
                            corpo.stream().anyMatch(zona -> golpe.caixa().interceta(zona.caixa())));
                }
            }
            verificar(posicionado, "Hitbox alcançável: " + comando.golpe());
            repetir(gestor, 1);
            verificar(defensor.vida() < vida, "Contacto resolve dano: " + comando.golpe());
        }
    }

    private static void verificarContactoNoMembro(GestorCombate gestor, ComponenteLutador jogador,
                                                  ComponenteLutador alvo, AcaoCombate acao, int arranque) {
        alvo.getEntity().setPosition(700, ComponenteLutador.CHAO_Y);
        repetir(gestor, 75);
        int vida = alvo.vida();
        jogador.atacar(acao);
        repetir(gestor, arranque);
        verificar(alvo.vida() == vida, "Golpe ainda em preparação: " + acao);
        var golpes = jogador.caixasNoMundo(TipoCaixa.HIT);
        var ponta = golpes.getFirst().caixa();
        var membro = golpes.subList(1, golpes.size());

        // Procura contacto com o membro a uma distância em que a caixa
        // original do punho ou do pé não toca em nenhuma zona do alvo.
        boolean posicionado = false;
        for (int desvio = 0; desvio <= 200 && !posicionado; desvio++) {
            // Inclui contactos a diferentes alturas, como contra um salto.
            int dy = desvio % 2 == 0 ? desvio : -desvio;
            for (int dx = 2; dx < 150 && !posicionado; dx++) {
                alvo.getEntity().setPosition(jogador.getEntity().getX() + dx, ComponenteLutador.CHAO_Y + dy);
                var corpo = alvo.caixasNoMundo(TipoCaixa.HURT);
                posicionado = corpo.stream().noneMatch(zona -> ponta.interceta(zona.caixa()))
                        && membro.stream().anyMatch(segmento ->
                                corpo.stream().anyMatch(zona -> segmento.caixa().interceta(zona.caixa())));
            }
        }
        verificar(posicionado, "Contacto isolado com o membro: " + jogador.personagem() + "/" + acao);
        repetir(gestor, 1);
        verificar(alvo.vida() == vida - 180, "O membro deve acertar sem contacto na ponta: " + acao);
        repetir(gestor, 25);
        verificar(alvo.vida() == vida - 180, "As peças do membro causam dano uma só vez: " + acao);
    }

    private ComponenteLutador criar(GestorCombate gestor, VistaLutador vista, LadoLutador lado, double x) {
        var lutador = new ComponenteLutador(lado, gestor, RepositorioFrames.combate(vista.personagem()), vista);
        FXGL.entityBuilder().at(x, ComponenteLutador.CHAO_Y).with(lutador).build();
        gestor.registar(lado, lutador);
        return lutador;
    }

    private static void repetir(GestorCombate gestor, int ticks) {
        for (int i = 0; i < ticks; i++) gestor.atualizar(1.0 / 60);
    }

    private static void verificar(boolean condicao, String mensagem) {
        if (!condicao) throw new AssertionError(mensagem);
    }

    public static void main(String[] args) {
        launch(args);
    }
}
