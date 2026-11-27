package pt.aepombal.tpi.ruinas;

import com.almasb.fxgl.app.GameApplication;
import com.almasb.fxgl.app.GameSettings;
import com.almasb.fxgl.entity.SpawnData;
import javafx.scene.image.ImageView;
import pt.aepombal.tpi.ruinas.componentes.ComponenteLutador;
import pt.aepombal.tpi.ruinas.componentes.VistaLutador;
import pt.aepombal.tpi.ruinas.logica.GestorCombate;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.Arena;
import pt.aepombal.tpi.ruinas.modelo.FrameCombate;
import pt.aepombal.tpi.ruinas.modelo.LadoLutador;
import pt.aepombal.tpi.ruinas.modelo.Personagem;
import pt.aepombal.tpi.ruinas.modelo.ProgressoCombate;
import pt.aepombal.tpi.ruinas.modelo.RepositorioFrames;

import java.nio.file.Path;
import java.util.Map;

public final class SintraIntegracaoTeste extends GameApplication {
    @Override
    protected void initSettings(GameSettings settings) {
        settings.setWidth(960);
        settings.setHeight(560);
        settings.setMainMenuEnabled(false);
        settings.setCloseConfirmation(false);
    }

    @Override
    protected void initGameVars(Map<String, Object> vars) {
        new StreetFrameApp().initGameVars(vars);
    }

    @Override
    protected void initGame() {
        try {
            var animacoes = RepositorioFrames.poses(Personagem.SINTRA);
            for (var acao : AcaoCombate.values()) {
                var frames = animacoes.get(acao).frames();
                if (acao.eAtaque()) {
                    verificar(frames.stream().anyMatch(FrameCombate::temHitbox), "Ataque sem contacto: " + acao);
                    if (!acao.eDirecional() && acao != AcaoCombate.ANTI_AIR_MP
                            && acao != AcaoCombate.ANTI_AIR_CROUCH_MP) {
                        verificar(frames.size() == 20, "Normal sem 20 poses: " + acao);
                    }
                }
                verificar(getClass().getResource(Personagem.SINTRA.caminhoPose(acao, frames.size() - 1))
                        != null, "Falta a última pose de " + acao);
            }

            ConfiguracaoPartida.ATUAL.selecionarPersonagem(0, Personagem.SINTRA);
            ConfiguracaoPartida.ATUAL.selecionarPersonagem(1, Personagem.LUTADOR_01);
            var gestor = new GestorCombate(Path.of("target", "sintra-recordes.csv"),
                    new ProgressoCombate(), true, Arena.ATRIO);
            var fabrica = new FabricaEntidades(gestor);
            var p1 = fabrica.criarLutador(new SpawnData(300, ComponenteLutador.CHAO_Y)
                    .put("lado", LadoLutador.JOGADOR)).getComponent(ComponenteLutador.class);
            var p2 = fabrica.criarLutador(new SpawnData(380, ComponenteLutador.CHAO_Y)
                    .put("lado", LadoLutador.OPONENTE)).getComponent(ComponenteLutador.class);
            verificar(p1.personagem() == Personagem.SINTRA && p2.personagem() == Personagem.LUTADOR_01,
                    "A fábrica deve carregar Sintra apenas para o lado escolhido");
            var vista = (VistaLutador) p1.getEntity().getViewComponent().getChildren().getLast();
            var sprite = (ImageView) vista.getChildren().getLast();
            var idle = sprite.getImage();
            p1.atacar(AcaoCombate.LP);
            verificar(p1.acao() == AcaoCombate.LP && sprite.getImage() != idle, "O jab tem de animar");
            for (int i = 0; i < 35; i++) gestor.atualizar(1.0 / 60);
            verificar(p2.vida() == 9700, "O jab deve acertar e aplicar o dano uma só vez: " + p2.vida());
            p1.moverParaFrente();
            p1.atacar(AcaoCombate.HP);
            verificar(p1.acao() == AcaoCombate.SOLAR_PLEXUS, "Frente + HP deve iniciar o pulso");
            p2.getEntity().setX(790);
            var pulso = (ImageView) vista.getChildren().getFirst();
            for (int i = 0; i < 40 && !pulso.isVisible(); i++) gestor.atualizar(1.0 / 60);
            verificar(pulso.isVisible() && pulso.getImage() != null, "O pulso deve mostrar a sua animação");
            var efeito = pulso.getImage();
            for (var personagem : Personagem.values()) {
                gestor.trocarPersonagem(LadoLutador.JOGADOR, personagem);
                verificar(p1.acao() == AcaoCombate.SOLAR_PLEXUS && pulso.isVisible() && pulso.getImage() == efeito,
                        "Todos os lutadores apresentam o mesmo Pulso no mesmo tick: " + personagem);
            }
            System.out.println("Sintra: 40 ações, normais com 20 poses, jab com dano e Pulso partilhado: OK");
            System.exit(0);
        } catch (Throwable error) {
            error.printStackTrace();
            System.exit(1);
        }
    }

    private static void verificar(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        launch(args);
    }
}
