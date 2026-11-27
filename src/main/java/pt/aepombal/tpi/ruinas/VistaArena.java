package pt.aepombal.tpi.ruinas;

import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import pt.aepombal.tpi.ruinas.modelo.Arena;

/** O menu e o combate partilham o mesmo enquadramento da fotografia. */
final class VistaArena {
    private VistaArena() { }

    static ImageView criar(Arena arena, double largura, double altura) {
        var recurso = VistaArena.class.getResource(arena.recurso());
        if (recurso == null) throw new IllegalStateException("Fundo em falta para " + arena.nome());
        Image imagem = new Image(recurso.toExternalForm());
        if (imagem.isError()) throw new IllegalStateException("Fundo inválido para " + arena.nome(), imagem.getException());

        double escala = Math.max(largura / imagem.getWidth(), altura / imagem.getHeight());
        double larguraVisivel = largura / escala;
        double alturaVisivel = altura / escala;
        ImageView vista = new ImageView(imagem);
        vista.setViewport(new Rectangle2D((imagem.getWidth() - larguraVisivel) / 2,
                (imagem.getHeight() - alturaVisivel) / 2, larguraVisivel, alturaVisivel));
        vista.setFitWidth(largura);
        vista.setFitHeight(altura);
        vista.setSmooth(true);
        return vista;
    }
}
