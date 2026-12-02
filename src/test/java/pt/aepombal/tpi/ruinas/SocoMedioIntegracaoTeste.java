package pt.aepombal.tpi.ruinas;

import com.almasb.fxgl.app.GameApplication;
import com.almasb.fxgl.app.GameSettings;
import com.almasb.fxgl.dsl.FXGL;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.paint.Color;
import pt.aepombal.tpi.ruinas.componentes.ComponenteLutador;
import pt.aepombal.tpi.ruinas.componentes.VistaLutador;
import pt.aepombal.tpi.ruinas.logica.GestorCombate;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.FaseAtaque;
import pt.aepombal.tpi.ruinas.modelo.Personagem;
import pt.aepombal.tpi.ruinas.modelo.ProgressoCombate;
import pt.aepombal.tpi.ruinas.modelo.TipoCaixa;

import java.nio.file.Path;
import java.util.Map;

/** Valida o relógio do MP e o feedback desenhado por contactos reais. */
public final class SocoMedioIntegracaoTeste extends GameApplication {
    @Override protected void initSettings(GameSettings settings) {
        settings.setWidth(960);
        settings.setHeight(560);
        settings.setMainMenuEnabled(false);
    }

    @Override protected void initGameVars(Map<String, Object> vars) {
        new StreetFrameApp().initGameVars(vars);
    }

    @Override protected void onUpdate(double tpf) {
        try {
            ConfiguracaoPartida.ATUAL.selecionarPersonagem(0, Personagem.LUTADOR_02);
            ConfiguracaoPartida.ATUAL.selecionarPersonagem(1, Personagem.LUTADOR_01);
            VistaLutador.prepararPartida(Personagem.LUTADOR_02, Personagem.LUTADOR_01);
            var gestor = new GestorCombate(Path.of("target", "soco-medio-teste.csv"), new ProgressoCombate(), true);
            FXGL.getGameWorld().addEntityFactory(new FabricaEntidades(gestor));
            gestor.criarMundo();
            var p1 = FXGL.getGameWorld().getEntitiesByType(TipoEntidade.JOGADOR).getFirst()
                    .getComponent(ComponenteLutador.class);
            var p2 = FXGL.getGameWorld().getEntitiesByType(TipoEntidade.OPONENTE).getFirst()
                    .getComponent(ComponenteLutador.class);
            var efeitos = (Canvas) FXGL.getGameScene().getContentRoot().lookup("#efeitos-combate");
            verificar(efeitos != null, "Camada de efeitos na partida");
            verificar(Math.round(p1.duracaoSegundos(AcaoCombate.MP) * 60) == 34, "Duração total do MP");

            p1.atacar(AcaoCombate.MP);
            avancar(gestor, 14);
            for (int tick = 0; tick < 6; tick++) {
                verificar(p1.frameAtual().temHitbox(), "Seis ticks de contacto");
                avancar(gestor, 1);
            }
            verificar(p1.faseAtaqueAtual() == FaseAtaque.RECUPERACAO, "Recuperação após o sexto tick ativo");
            avancar(gestor, 42);

            int vida = p2.vida();
            p2.getEntity().setX(p1.getEntity().getX() + 63);
            p2.moverParaTras();
            p1.atacar(AcaoCombate.MP);
            avancar(gestor, 14);
            verificar(!p1.acertoRegistado() && p2.guarda() == 100, "Sem contacto durante a preparação");
            avancar(gestor, 1);
            verificar(p1.acertoRegistado() && p2.vida() == vida && p2.guarda() < 100, "MP bloqueado no primeiro tick ativo");
            verificar(alturaEfeito(efeitos, true) >= 80, "O bloqueio desenha o arco azul");
            p2.parar();
            avancar(gestor, 50);
            verificar(alturaEfeito(efeitos, true) == 0, "O arco desaparece");

            p2.getEntity().setX(p1.getEntity().getX() + 63);
            p1.atacar(AcaoCombate.MP);
            avancar(gestor, 14);
            int dano = p1.frameAtual().caixasDoTipo(TipoCaixa.HIT).getFirst().dano();
            avancar(gestor, 1);
            verificar(p2.vida() == vida - dano, "MP limpo aplica o dano do frame de contacto");
            verificar(alturaEfeito(efeitos, false) > 0 && alturaEfeito(efeitos, true) == 0,
                    "O impacto limpo tem brilho laranja");
            System.out.println("MP Lutador 02: preparação, contacto, recuperação, bloqueio e efeitos OK");
            System.exit(0);
        } catch (Throwable erro) {
            erro.printStackTrace();
            System.exit(1);
        }
    }

    private static int alturaEfeito(Canvas efeitos, boolean azul) {
        var parametros = new SnapshotParameters();
        parametros.setFill(Color.TRANSPARENT);
        var imagem = efeitos.snapshot(parametros, null);
        var pixeis = imagem.getPixelReader();
        int topo = (int) imagem.getHeight(), fundo = -1;
        for (int y = 0; y < imagem.getHeight(); y++) {
            for (int x = 0; x < imagem.getWidth(); x++) {
                var cor = pixeis.getColor(x, y);
                boolean corEsperada = azul ? cor.getBlue() - cor.getRed() > .15
                        : cor.getRed() - cor.getBlue() > .15;
                if (cor.getOpacity() > .4 && corEsperada) {
                    topo = Math.min(topo, y);
                    fundo = y;
                    break;
                }
            }
        }
        return Math.max(0, fundo - topo + 1);
    }

    private static void avancar(GestorCombate gestor, int ticks) {
        for (int i = 0; i < ticks; i++) gestor.atualizar(1.0 / 60);
    }

    private static void verificar(boolean condicao, String mensagem) {
        if (!condicao) throw new AssertionError(mensagem);
    }

    public static void main(String[] args) {
        launch(args);
    }
}
