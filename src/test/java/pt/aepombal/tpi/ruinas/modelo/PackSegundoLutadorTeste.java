package pt.aepombal.tpi.ruinas.modelo;

import java.awt.image.BufferedImage;
import java.util.Properties;
import javax.imageio.ImageIO;

/** Valida todas as sequências próprias do segundo lutador. */
public final class PackSegundoLutadorTeste {
    private static final String ROOT = "/assets/textures/fighters/fighter_02_hd/";

    public static void main(String[] args) throws Exception {
        int actions = 0, attacks = 0, poses = 0;
        int alturaEmPe;
        try (var idle = PackSegundoLutadorTeste.class.getResourceAsStream(ROOT + "idle/idle_001.png")) {
            alturaEmPe = verificarSilhueta(ImageIO.read(idle), "idle/1");
        }
        for (var action : AcaoCombate.values()) {
            String folder = ROOT + action.pastaAssets() + "/";
            try (var stream = PackSegundoLutadorTeste.class.getResourceAsStream(folder + "animacao.properties")) {
                if (action == AcaoCombate.IDLE) {
                    check(stream == null, "Idle é carregado pela pasta própria sem manifesto");
                    continue;
                }
                check(stream != null, "Falta movimento: " + action);
                Properties properties = new Properties();
                properties.load(stream);
                int count = Integer.parseInt(properties.getProperty("poses"));
                if (action.eAtaque()) {
                    attacks++;
                    check(count == 30, "Cada ataque deve ter 30 poses: " + action);
                    var plan = new PlanoVisualAtaque(
                            Integer.parseInt(properties.getProperty("preparacao")),
                            Integer.parseInt(properties.getProperty("ativos")),
                            Integer.parseInt(properties.getProperty("recuperacao")));
                    check(plan.quantidade() == count, "Plano visual não corresponde aos PNGs");
                } else check(count >= 8 && count <= 24, "Contagem de movimento inesperada: " + action);
                for (int i = 1; i <= count; i++) {
                    try (var png = PackSegundoLutadorTeste.class.getResourceAsStream(
                            folder + action.pastaAssets() + "_%03d.png".formatted(i))) {
                        check(png != null, "Falta pose " + action + "/" + i);
                        var image = ImageIO.read(png);
                        int altura = verificarSilhueta(image, action + "/" + i);
                        if (action.eAtaque() && action.eAgachado() && (i == 1 || i == count)) {
                            check(altura <= alturaEmPe * 0.85, "O ataque tem de começar e terminar agachado: " + action);
                        }
                    }
                }
                check(PackSegundoLutadorTeste.class.getResource(folder + action.pastaAssets()
                        + "_%03d.png".formatted(count + 1)) == null, "Pose fora do manifesto: " + action);
                actions++;
                poses += count;
            }
        }
        check(actions == 39, "Devem existir 39 movimentos próprios, além do idle");
        check(attacks == 25, "Devem existir 25 ataques próprios");
        System.out.println("Pack completo: " + actions + " movimentos, " + poses + " poses reais: OK");
    }

    private static int verificarSilhueta(BufferedImage image, String nome) {
        check(image != null && image.getWidth() == 512 && image.getHeight() == 448,
                "Dimensões HD incorretas: " + nome);
        check(image.getColorModel().hasAlpha(), "Falta alpha: " + nome);
        int pixels = 0, left = 512, right = -1, top = 448, bottom = -1;
        int[] row = new int[image.getWidth()];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRGB(0, y, row.length, 1, row, 0, row.length);
            for (int x = 0; x < row.length; x++) {
                int alpha = row[x] >>> 24;
                if (alpha == 0) continue;
                pixels++;
                left = Math.min(left, x);
                right = Math.max(right, x);
                bottom = y;
                if (alpha >= 32) top = Math.min(top, y);
            }
        }
        check(left >= 32 && right < 480, "Recorte fora da tela: " + nome);
        check(pixels > 3200 && bottom == 431, "Silhueta vazia ou chão desalinhado: " + nome);
        return bottom - top + 1;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
