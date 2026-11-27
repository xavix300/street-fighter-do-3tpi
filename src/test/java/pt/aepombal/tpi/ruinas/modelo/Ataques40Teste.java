package pt.aepombal.tpi.ruinas.modelo;

import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import javax.imageio.ImageIO;

/** Preserva as quarenta poses distintas da folha do jab. */
public final class Ataques40Teste {
    public static void main(String[] args) throws Exception {
        var personagem = Personagem.LUTADOR_01;
        var sequencia = RepositorioFrames.poses(personagem).get(AcaoCombate.LP);
        verificar(sequencia.frames().size() == 40, "O jab deve usar as 40 poses da folha");
        var hashes = new HashSet<String>();
        var digest = MessageDigest.getInstance("SHA-256");
        for (int i = 0; i < 40; i++) {
            String caminho = personagem.caminhoPose(AcaoCombate.LP, i);
            try (var input = Ataques40Teste.class.getResourceAsStream(caminho)) {
                verificar(input != null, "Falta " + caminho);
                var bytes = input.readAllBytes();
                hashes.add(HexFormat.of().formatHex(digest.digest(bytes)));
                var imagem = ImageIO.read(new java.io.ByteArrayInputStream(bytes));
                verificar(imagem.getWidth() == 512 && imagem.getHeight() == 448, "Dimensão: " + caminho);
                var pose = sequencia.frame(i);
                for (var golpe : pose.caixasDoTipo(TipoCaixa.HIT)) {
                    var caixa = golpe.caixa();
                    int x = (int) ((caixa.x() + 32 + caixa.largura()/2) * 4);
                    int y = (int) ((caixa.y() + caixa.altura()/2) * 4);
                    verificar((imagem.getRGB(x,y) >>> 24) > 100, "Punho desalinhado na pose " + (i+1));
                }
            }
        }
        verificar(hashes.size() == 40, "Frames repetidos no jab");
        System.out.println("Lutador 01: 40 poses de jab com contacto sincronizado: OK");
    }

    private static void verificar(boolean condicao, String mensagem) {
        if (!condicao) throw new AssertionError(mensagem);
    }
}
