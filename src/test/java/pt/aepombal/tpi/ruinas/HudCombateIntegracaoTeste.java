package pt.aepombal.tpi.ruinas;

import com.almasb.fxgl.app.GameApplication;
import com.almasb.fxgl.app.GameSettings;
import com.almasb.fxgl.dsl.FXGL;
import javafx.scene.image.ImageView;
import javafx.scene.text.Text;
import pt.aepombal.tpi.ruinas.componentes.ComponenteLutador;
import pt.aepombal.tpi.ruinas.componentes.VistaLutador;
import pt.aepombal.tpi.ruinas.logica.GestorCombate;
import pt.aepombal.tpi.ruinas.modelo.Arena;
import pt.aepombal.tpi.ruinas.modelo.Caixa;
import pt.aepombal.tpi.ruinas.modelo.CaixaFrame;
import pt.aepombal.tpi.ruinas.modelo.LadoLutador;
import pt.aepombal.tpi.ruinas.modelo.Personagem;
import pt.aepombal.tpi.ruinas.modelo.ProgressoCombate;
import pt.aepombal.tpi.ruinas.modelo.RepositorioFrames;
import pt.aepombal.tpi.ruinas.modelo.TipoAcerto;
import pt.aepombal.tpi.ruinas.modelo.TipoCaixa;

import java.nio.file.Path;
import java.util.Map;

/** Integra o relógio de combate com o HUD e o resultado por tempo. */
public final class HudCombateIntegracaoTeste extends GameApplication {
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
            var gestor = novoGestor();
            var jogador = lutador(gestor, LadoLutador.JOGADOR, Personagem.LUTADOR_01, 150);
            var oponente = lutador(gestor, LadoLutador.OPONENTE, Personagem.LUTADOR_02, 680);
            var hud = HudCombate.criar(Arena.ATRIO);
            var relogio = (Text) hud.lookup("#tempo-ronda");
            var retrato1 = (ImageView) hud.lookup("#retrato-p1");
            var retrato2 = (ImageView) hud.lookup("#retrato-p2");
            verificar(retrato1.getImage() != retrato2.getImage(), "Cada lado apresenta o seu lutador");
            verificar(retrato1.localToScene(retrato1.getBoundsInLocal()).getMaxX() < 104
                    && retrato2.localToScene(retrato2.getBoundsInLocal()).getMinX() > 856,
                    "Retratos nos extremos das barras");
            var foto = retrato2.getImage();
            gestor.trocarPersonagem(LadoLutador.OPONENTE, Personagem.SINTRA);
            verificar(retrato2.getImage() != foto && retrato2.getAccessibleText().equals("Sintra"),
                    "Troca de lutador atualiza o retrato");

            verificar(relogio.getText().equals("99"), "Relógio começa aos 99");
            avancar(gestor, 59);
            gestor.atualizarAte(100_000_000L);
            gestor.reiniciarRelogio();
            gestor.atualizarAte(50_000_000_000L);
            verificar(relogio.getText().equals("99"), "A pausa não gasta tempo de ronda");
            avancar(gestor, 1);
            verificar(relogio.getText().equals("98"), "Um segundo conta 60 ticks");

            var golpe = new CaixaFrame(TipoCaixa.HIT, "teste", new Caixa(0, 0, 1, 1), 360, 12, 8);
            oponente.receberImpacto(golpe, false, TipoAcerto.NORMAL);
            avancar(gestor, 98 * 60 - 1);
            verificar(gestor.rondaAtiva() && relogio.getText().equals("01"), "A ronda continua no último tick");
            avancar(gestor, 1);
            verificar(!gestor.rondaAtiva() && relogio.getText().equals("00")
                    && gestor.avisoArena().titulo().equals("TEMPO ESGOTADO")
                    && gestor.avisoArena().detalhe().equals("P1 VENCEU")
                    && jogador.vida() > oponente.vida() && oponente.vida() > 0,
                    "A vida restante decide o vencedor por tempo");

            var empate = novoGestor();
            lutador(empate, LadoLutador.JOGADOR, Personagem.LUTADOR_01, 150);
            lutador(empate, LadoLutador.OPONENTE, Personagem.LUTADOR_01, 680);
            avancar(empate, 99 * 60);
            verificar(!empate.rondaAtiva() && empate.avisoArena().detalhe().equals("PARTIDA EMPATADA"),
                    "Vida igual dá empate");
            System.out.println("HUD: retratos, substituição de personagem, pausa e resultado por tempo OK");
            System.exit(0);
        } catch (Throwable erro) {
            erro.printStackTrace();
            System.exit(1);
        }
    }

    private static GestorCombate novoGestor() {
        FXGL.set("tempoRonda", GestorCombate.DURACAO_RONDA);
        return new GestorCombate(Path.of("target", "hud-teste.csv"), new ProgressoCombate(), true, Arena.ATRIO);
    }

    private static ComponenteLutador lutador(GestorCombate gestor, LadoLutador lado, Personagem personagem, double x) {
        var lutador = new ComponenteLutador(lado, gestor, RepositorioFrames.combate(personagem),
                new VistaLutador(lado, personagem));
        FXGL.entityBuilder().at(x, ComponenteLutador.CHAO_Y).with(lutador).build();
        gestor.registar(lado, lutador);
        return lutador;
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
