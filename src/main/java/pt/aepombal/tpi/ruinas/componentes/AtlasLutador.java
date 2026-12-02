package pt.aepombal.tpi.ruinas.componentes;

import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.Personagem;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Atlas antigos interpolados e atlas de combate com uma imagem por tick. */
final class AtlasLutador {
    static final int POSES = 60;
    private static final int LARGURA_HD = 512;
    private static final int ALTURA_HD = 448;
    private static final int COLUNAS_HD = 8;
    private static final int MAX_CACHE = 10;
    private static final int MAX_PIXEIS = 30_000_000;
    private static final Grelha LEGADA = new Grelha(0, 0, 256, 224, 10, POSES, 4);
    private static final Map<Personagem, Map<AcaoCombate, Grelha>> GRELHAS = new EnumMap<>(Personagem.class);
    private static final LinkedHashMap<Chave, AtlasLutador> CACHE = new LinkedHashMap<>(16, .75f, true);
    private static Map<Chave, AtlasLutador> atlasDaPartida = Map.of();

    private record Grelha(int x, int y, int largura, int altura, int colunas, int quadros, int densidade) {
        Grelha {
            if (x < 0 || y < 0 || largura < 1 || altura < 1 || largura > LARGURA_HD - x
                    || altura > ALTURA_HD - y || quadros < 1 || quadros > POSES
                    || densidade < 1 || densidade > 4 || largura * densidade % 4 != 0
                    || altura * densidade % 4 != 0) {
                throw new IllegalArgumentException("Célula do atlas inválida");
            }
        }

        int larguraCelula() { return largura * densidade / 4; }
        int alturaCelula() { return altura * densidade / 4; }
        int larguraAtlas() { return larguraCelula() * colunas; }
        int alturaAtlas() { return alturaCelula() * ((quadros + colunas - 1) / colunas); }
        int pixeis() { return larguraAtlas() * alturaAtlas(); }

        Rectangle2D area(int pose) {
            return new Rectangle2D(pose % colunas * larguraCelula(), pose / colunas * alturaCelula(),
                    larguraCelula(), alturaCelula());
        }
    }

    private record Chave(Personagem personagem, AcaoCombate acao) { }

    private final Image imagem;
    private final Grelha grelha;

    private AtlasLutador(Image imagem, Grelha grelha) {
        this.imagem = imagem;
        this.grelha = grelha;
    }

    static synchronized AtlasLutador preCarregado(Personagem personagem, AcaoCombate acao) {
        var chave = new Chave(personagem, acao);
        var atlas = atlasDaPartida.get(chave);
        if (atlas == null) atlas = CACHE.get(chave);
        return atlas != null && atlas.disponivel() ? atlas : null;
    }

    static synchronized AtlasLutador abrir(Personagem personagem, AcaoCombate acao, boolean emFundo) {
        var chave = new Chave(personagem, acao);
        var preparado = atlasDaPartida.get(chave);
        if (preparado != null) return preparado;
        var atlas = CACHE.get(chave);
        if (atlas != null && (emFundo || atlas.imagem == null || atlas.imagem.getProgress() == 1)) return atlas;
        var recurso = AtlasLutador.class.getResource(personagem.caminhoAtlas(acao));
        var grelha = GRELHAS.computeIfAbsent(personagem, AtlasLutador::lerGrelhas).getOrDefault(acao, LEGADA);
        var novo = new AtlasLutador(recurso == null ? null : new Image(recurso.toExternalForm(), emFundo), grelha);
        CACHE.put(chave, novo);
        while (CACHE.size() > MAX_CACHE || pixeisEmCache() > MAX_PIXEIS) CACHE.pollFirstEntry();
        return novo;
    }

    static synchronized void prepararPartida(Personagem primeiro, Personagem segundo) {
        var novos = new LinkedHashMap<Chave, AtlasLutador>();
        for (var personagem : new Personagem[]{primeiro, segundo}) {
            for (var acao : AcaoCombate.values()) {
                if (!personagem.permiteAtaque(acao) && acao != AcaoCombate.IDLE
                        && acao != AcaoCombate.CROUCH && acao != AcaoCombate.LOW_BLOCK) continue;
                var chave = new Chave(personagem, acao);
                if (novos.containsKey(chave)) continue;
                var atlas = abrir(personagem, acao, false);
                if (atlas.disponivel()) novos.put(chave, atlas);
            }
        }
        novos.keySet().forEach(CACHE::remove);
        atlasDaPartida = Map.copyOf(novos);
    }

    private static int pixeisEmCache() {
        return CACHE.values().stream().filter(atlas -> atlas.imagem != null).mapToInt(atlas -> atlas.grelha.pixeis()).sum();
    }

    private static Map<AcaoCombate, Grelha> lerGrelhas(Personagem personagem) {
        String caminho = personagem.caminhoLayoutAtlas();
        try (var ficheiro = AtlasLutador.class.getResourceAsStream(caminho)) {
            if (ficheiro == null) return Map.of();
            var grelhas = new EnumMap<AcaoCombate, Grelha>(AcaoCombate.class);
            var leitor = new BufferedReader(new InputStreamReader(ficheiro, StandardCharsets.UTF_8));
            for (String linha; (linha = leitor.readLine()) != null;) {
                if (linha.isBlank() || linha.startsWith("#")) continue;
                String[] campos = linha.split(";", -1);
                var acao = AcaoCombate.porCodigo(campos[0]);
                var grelha = new Grelha(Integer.parseInt(campos[1]), Integer.parseInt(campos[2]),
                        Integer.parseInt(campos[3]), Integer.parseInt(campos[4]), COLUNAS_HD,
                        campos.length == 7 ? Integer.parseInt(campos[5]) : POSES,
                        campos.length == 7 ? Integer.parseInt(campos[6]) : 4);
                if (grelhas.put(acao, grelha) != null) throw new IllegalArgumentException("Ação duplicada: " + acao);
            }
            return grelhas;
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Layout de sprites inválido: " + caminho, e);
        }
    }

    boolean disponivel() {
        return imagem != null && !imagem.isError() && imagem.getPixelReader() != null
                && imagem.getWidth() == grelha.larguraAtlas() && imagem.getHeight() == grelha.alturaAtlas();
    }

    boolean hd() { return grelha != LEGADA; }
    boolean porTick() { return grelha.quadros() != POSES; }
    Image imagem() { return imagem; }
    Rectangle2D area(int pose) { return grelha.area(pose); }
    double x() { return -32 + grelha.x() / escala(); }
    double y() { return grelha.y() / escala(); }
    double largura() { return grelha.largura() / escala(); }
    double altura() { return grelha.altura() / escala(); }
    private double escala() { return hd() ? 4 : 2; }

    int quadro(int pose, int quantidade, double progresso) {
        if (porTick()) return Math.min(grelha.quadros() - 1, pose * grelha.quadros() / quantidade);
        return indice(pose, quantidade, progresso);
    }

    Image quadroCompleto(int pose) {
        var area = area(pose);
        int x = (int) area.getMinX(), y = (int) area.getMinY();
        if (!hd()) {
            return new WritableImage(imagem.getPixelReader(), x, y, grelha.largura(), grelha.altura());
        }
        var quadro = new WritableImage(LARGURA_HD, ALTURA_HD);
        var leitor = imagem.getPixelReader();
        var escritor = quadro.getPixelWriter();
        if (grelha.densidade() == 4) {
            escritor.setPixels(grelha.x(), grelha.y(), grelha.largura(), grelha.altura(), leitor, x, y);
        } else {
            for (int linha = 0; linha < grelha.altura(); linha++) {
                for (int coluna = 0; coluna < grelha.largura(); coluna++) {
                    escritor.setArgb(grelha.x() + coluna, grelha.y() + linha,
                            leitor.getArgb(x + coluna * grelha.densidade() / 4,
                                    y + linha * grelha.densidade() / 4));
                }
            }
        }
        return quadro;
    }

    static int indice(int pose, int quantidade, double progresso) {
        int inicio = pose * POSES / quantidade;
        int fim = (pose + 1) * POSES / quantidade;
        return Math.min(POSES - 1, inicio + Math.min(fim - inicio - 1,
                (int) (Math.clamp(progresso, 0, 1) * (fim - inicio))));
    }
}
