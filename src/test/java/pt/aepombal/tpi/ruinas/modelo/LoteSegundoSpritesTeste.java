package pt.aepombal.tpi.ruinas.modelo;

import java.util.List;
import java.util.Properties;

/** Valida os ataques de chão no pacote de compatibilidade. */
public final class LoteSegundoSpritesTeste {
    private static final String ROOT = "/assets/textures/fighters/fighter_02/";

    public static void main(String[] args) throws Exception {
        var actions = List.of("hp", "lk", "mk", "hk", "crouch_lp", "crouch_lk",
                "crouch_mp", "crouch_hp", "crouch_mk", "crouch_hk");
        for (var action : actions) {
            Properties data = new Properties();
            try (var stream = LoteSegundoSpritesTeste.class.getResourceAsStream(ROOT + action + "/animacao.properties")) {
                check(stream != null, "Falta configuração");
                data.load(stream);
            }
            check(Integer.parseInt(data.getProperty("poses")) == 30, "Contagem incorreta");
            int phases = Integer.parseInt(data.getProperty("preparacao"))
                    + Integer.parseInt(data.getProperty("ativos"))
                    + Integer.parseInt(data.getProperty("recuperacao"));
            check(phases == 30, "Fases não correspondem aos PNGs");
            for (int i = 1; i <= 30; i++) {
                check(LoteSegundoSpritesTeste.class.getResource(
                        ROOT + action + "/" + action + "_%03d.png".formatted(i)) != null,
                        "Falta pose aprovada");
            }
            check(LoteSegundoSpritesTeste.class.getResource(ROOT + action + "/"
                    + action + "_%03d.png".formatted(30 + 1)) == null,
                    "Ficou uma pose antiga excedente");
        }
        System.out.println("Lote 02: dez ataques com 30 poses cada: OK");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
