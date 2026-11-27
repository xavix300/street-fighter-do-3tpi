package pt.aepombal.tpi.ruinas.componentes;

import javafx.scene.Group;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.transform.Scale;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.DefinicaoAnimacao;
import pt.aepombal.tpi.ruinas.modelo.LadoLutador;
import pt.aepombal.tpi.ruinas.modelo.Personagem;
import pt.aepombal.tpi.ruinas.modelo.RepositorioFrames;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/** Mostra a pose HD selecionada pelo relógio de combate. */
public final class VistaLutador extends Group {
    private static final ConcurrentHashMap<String, Image> RETRATOS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Pose, Sprite> SPRITES = new ConcurrentHashMap<>();
    private static final int LARGURA_PNG = 512;
    private static final int ALTURA_PNG = 448;
    private static boolean preparados;

    private record Pose(Personagem personagem, AcaoCombate acao, int indice) { }
    private record Sprite(Image imagem, double x, double y) { }

    private final ImageView sprite = new ImageView();
    private final ImageView pulso = new ImageView();
    private final Scale espelho = new Scale(1, 1, 32, 0);
    private Personagem personagem;
    private AcaoCombate acaoVisivel;
    private int poseVisivel;
    private AtlasLutador atlasVisivel;
    private int quadroVisual = -1;

    public VistaLutador(LadoLutador lado) {
        this(lado, Personagem.LUTADOR_01);
    }

    public VistaLutador(LadoLutador lado, Personagem personagem) {
        this.personagem = Objects.requireNonNull(personagem);
        getTransforms().add(new Scale(ComponenteLutador.ESCALA, ComponenteLutador.ESCALA, 0, 0));
        sprite.setSmooth(true);
        sprite.setPreserveRatio(true);
        sprite.getTransforms().add(espelho);
        pulso.setVisible(false);
        pulso.setSmooth(true);
        pulso.setFitWidth(24);
        pulso.setFitHeight(16);
        pulso.getTransforms().add(espelho);
        pulso.setViewOrder(-1);
        getChildren().addAll(pulso, sprite);
        olharPara(lado.orientacao());
        var idle = AtlasLutador.preCarregado(personagem, AcaoCombate.IDLE);
        if (idle == null) mostrar(AcaoCombate.IDLE, 0);
        else mostrarQuadro(idle, 0);
    }

    public Personagem personagem() { return personagem; }

    public void definirPersonagem(Personagem nova) {
        personagem = Objects.requireNonNull(nova);
        acaoVisivel = null;
        pulso.setVisible(false);
        if (atlasVisivel != null) {
            var idle = AtlasLutador.abrir(nova, AcaoCombate.IDLE, false);
            if (idle.disponivel()) {
                mostrarQuadro(idle, 0);
                return;
            }
            atlasVisivel = null;
        }
        mostrar(AcaoCombate.IDLE, 0);
    }

    public void olharPara(int orientacao) {
        espelho.setX(orientacao < 0 ? -1 : 1);
    }

    public void mostrar(AcaoCombate acao, int pose) {
        if (atlasVisivel != null || acao == acaoVisivel && pose == poseVisivel) return;
        Sprite recorte = SPRITES.computeIfAbsent(new Pose(personagem, acao, pose),
                quadro -> recortar(quadro, new int[LARGURA_PNG * ALTURA_PNG]));
        sprite.setX(recorte.x());
        sprite.setY(recorte.y());
        sprite.setFitWidth(recorte.imagem().getWidth() / 4);
        sprite.setFitHeight(recorte.imagem().getHeight() / 4);
        sprite.setViewport(null);
        sprite.setImage(recorte.imagem());
        atlasVisivel = null;
        acaoVisivel = acao;
        poseVisivel = pose;
    }

    void mostrar(DefinicaoAnimacao combate, int pose, double tempo) {
        if (atlasVisivel != null) return;
        var arte = RepositorioFrames.poses(personagem).get(combate.acao());
        int indice = combate.acao().eAtaque() && combate != arte
                ? arte.planoVisualAtaque(arte.frames().size()).indice(combate, pose, tempo)
                : pose;
        mostrar(combate.acao(), indice);
    }

    void apresentarAnimacao(DefinicaoAnimacao combate, int pose, double progresso) {
        var acao = combate.acao();
        var atlas = AtlasLutador.abrir(personagem, acao, true);
        // Durante a descodificação, manter a última imagem inteira.
        if (!atlas.disponivel()) return;
        var arte = RepositorioFrames.poses(personagem).get(acao);
        int quadro;
        if (acao.eAtaque() && combate != arte) {
            double tempo = Math.min(progresso, Math.nextDown(1.0)) * combate.frame(pose).duracaoFrames();
            quadro = arte.planoVisualAtaque(AtlasLutador.POSES).indice(combate, pose, tempo);
        } else {
            quadro = AtlasLutador.indice(pose, combate.frames().size(), progresso);
        }
        mostrarQuadro(atlas, quadro);
    }

    private void mostrarQuadro(AtlasLutador atlas, int quadro) {
        if (atlas == atlasVisivel && quadro == quadroVisual) return;
        sprite.setX(-32);
        sprite.setY(0);
        sprite.setFitWidth(128);
        sprite.setFitHeight(112);
        sprite.setViewport(AtlasLutador.area(quadro));
        sprite.setImage(atlas.imagem());
        atlasVisivel = atlas;
        quadroVisual = quadro;
    }

    /** O Pulso usa a hitbox comum do golpe; a energia acompanha a pose. */
    void mostrarPulso(AcaoCombate acao, int pose, boolean contacto) {
        int passo = pose - 7;
        if (acao != AcaoCombate.SOLAR_PLEXUS || passo < 0 || passo >= 8) {
            pulso.setVisible(false);
            return;
        }
        String efeito = contacto ? "pulse_impact" : "pulse_projectile";
        String caminho = Personagem.SINTRA.pastaSprites() + "fx/" + efeito + "/"
                + efeito + "_%02d.png".formatted(passo + 1);
        pulso.setImage(RETRATOS.computeIfAbsent(caminho, VistaLutador::carregar));
        pulso.setX(70 + passo * 2);
        pulso.setY(43);
        pulso.setVisible(true);
    }

    public static Image imagem(Personagem personagem, AcaoCombate acao, int pose) {
        return RETRATOS.computeIfAbsent(personagem.caminhoPose(acao, pose), caminho -> {
            var atlas = AtlasLutador.abrir(personagem, acao, false);
            if (!atlas.disponivel()) return carregar(caminho);
            var definicao = RepositorioFrames.poses(personagem).get(acao);
            var area = AtlasLutador.area(AtlasLutador.indice(pose, definicao.frames().size(), 0));
            return new WritableImage(atlas.imagem().getPixelReader(), (int) area.getMinX(), (int) area.getMinY(),
                    AtlasLutador.LARGURA, AtlasLutador.ALTURA);
        });
    }

    public static void prepararIdle(Personagem personagem) {
        AtlasLutador.abrir(personagem, AcaoCombate.IDLE, false);
    }

    /** Executado pela tarefa da cena de carregamento, antes de começar a ronda. */
    public static synchronized void prepararCombate() {
        if (preparados) return;
        int[] pixels = new int[LARGURA_PNG * ALTURA_PNG];
        for (Personagem personagem : Personagem.values()) {
            RepositorioFrames.poses(personagem).forEach((acao, definicao) -> {
                // Os atlas são carregados por ação. Evita descodificar também todo o pack antigo.
                if (VistaLutador.class.getResource(personagem.caminhoAtlas(acao)) != null) return;
                for (int i = 0; i < definicao.frames().size(); i++) {
                    SPRITES.computeIfAbsent(new Pose(personagem, acao, i), pose -> recortar(pose, pixels));
                }
            });
        }
        preparados = true;
    }

    private static Sprite recortar(Pose pose, int[] pixels) {
        String caminho = pose.personagem().caminhoPose(pose.acao(), pose.indice());
        Image imagem = carregar(caminho);
        if (imagem.getWidth() != LARGURA_PNG || imagem.getHeight() != ALTURA_PNG) {
            throw new IllegalStateException("Dimensões inválidas: " + caminho);
        }
        int largura = LARGURA_PNG, altura = ALTURA_PNG;
        var leitor = imagem.getPixelReader();
        leitor.getPixels(0, 0, largura, altura, PixelFormat.getIntArgbPreInstance(), pixels, 0, largura);
        int esquerda = largura, cima = altura, direita = -1, fundo = -1;
        for (int y = 0; y < altura; y++) {
            for (int x = 0; x < largura; x++) {
                if (pixels[y * largura + x] >>> 24 == 0) continue;
                esquerda = Math.min(esquerda, x);
                cima = Math.min(cima, y);
                direita = Math.max(direita, x);
                fundo = y;
            }
        }
        if (fundo < 0) throw new IllegalStateException("Sprite vazio: " + caminho);
        var recorte = new WritableImage(leitor, esquerda, cima, direita - esquerda + 1, fundo - cima + 1);
        return new Sprite(recorte, -32 + esquerda / 4.0, cima / 4.0);
    }

    private static Image carregar(String caminho) {
        try (var png = VistaLutador.class.getResourceAsStream(caminho)) {
            if (png == null) throw new IllegalStateException("Falta sprite: " + caminho);
            Image imagem = new Image(png);
            if (imagem.isError()) throw new IllegalStateException("PNG inválido: " + caminho, imagem.getException());
            return imagem;
        } catch (IOException e) {
            throw new IllegalStateException("Não foi possível ler " + caminho, e);
        }
    }
}
