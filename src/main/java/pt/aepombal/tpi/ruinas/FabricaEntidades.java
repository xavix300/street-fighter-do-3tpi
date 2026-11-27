package pt.aepombal.tpi.ruinas;

import com.almasb.fxgl.dsl.FXGL;
import com.almasb.fxgl.entity.Entity;
import com.almasb.fxgl.entity.EntityFactory;
import com.almasb.fxgl.entity.SpawnData;
import com.almasb.fxgl.entity.Spawns;
import javafx.beans.binding.Bindings;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Rectangle;
import pt.aepombal.tpi.ruinas.componentes.ComponenteLutador;
import pt.aepombal.tpi.ruinas.componentes.VistaLutador;
import pt.aepombal.tpi.ruinas.logica.GestorCombate;
import pt.aepombal.tpi.ruinas.modelo.Arena;
import pt.aepombal.tpi.ruinas.modelo.LadoLutador;
import pt.aepombal.tpi.ruinas.modelo.RepositorioFrames;

// [IA] Fábrica concentrada para criar a arena e os dois lutadores do jogo de luta.
/** Cria as entidades visuais da arena. As texturas entram depois da lógica de combate. */
public final class FabricaEntidades implements EntityFactory {

    private final GestorCombate gestor;

    public FabricaEntidades(GestorCombate gestor) {
        this.gestor = gestor;
    }

    @Spawns("arena")
    public Entity criarArena(SpawnData data) {
        var fundo = VistaArena.criar(gestor.arena(), 960, 560);
        var construtor = FXGL.entityBuilder(data).type(TipoEntidade.ARENA).view(fundo);
        if (gestor.arena() == Arena.ATRIO) {
            var painel = new PainelAtrio(gestor, fundo);
            construtor.view(painel.vista()).with(painel);
        }
        return construtor.build();
    }

    @Spawns("lutador")
    public Entity criarLutador(SpawnData data) {
        LadoLutador lado = data.get("lado");
        Rectangle limiteColisao = new Rectangle(ComponenteLutador.LARGURA,
                ComponenteLutador.ALTURA, Color.TRANSPARENT);
        VistaLutador vista = new VistaLutador(lado,
                ConfiguracaoPartida.ATUAL.personagem(lado == LadoLutador.JOGADOR ? 0 : 1));
        Ellipse sombra = new Ellipse(ComponenteLutador.LARGURA / 2, ComponenteLutador.ALTURA, 49, 12);
        sombra.setFill(new RadialGradient(0, 0, .5, .5, .5, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#03080E", .58)), new Stop(1, Color.TRANSPARENT)));

        ComponenteLutador lutador = new ComponenteLutador(lado, gestor, RepositorioFrames.combate(vista.personagem()), vista);
        var construtor = FXGL.entityBuilder(data)
                .type(lado == LadoLutador.JOGADOR ? TipoEntidade.JOGADOR : TipoEntidade.OPONENTE)
                .viewWithBBox(limiteColisao)
                .view(sombra)
                .view(vista)
                .collidable()
                .with(lutador);

        if (lado == LadoLutador.OPONENTE && !gestor.doisJogadores()) {
            var comportamento = gestor.dificuldade().criarComportamento(gestor);
            construtor.with(comportamento);
            gestor.registarOponenteAutomatico(comportamento);
        }

        Entity entidade = construtor.build();
        var alturaSalto = Bindings.subtract(ComponenteLutador.CHAO_Y, entidade.yProperty());
        sombra.translateXProperty().bind(vista.translateXProperty());
        sombra.translateYProperty().bind(alturaSalto);
        sombra.opacityProperty().bind(Bindings.createDoubleBinding(
                () -> Math.clamp(1 - alturaSalto.get() / 205, .24, 1), alturaSalto));
        gestor.registar(lado, lutador);
        return entidade;
    }
}
