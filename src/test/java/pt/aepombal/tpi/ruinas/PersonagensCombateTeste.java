package pt.aepombal.tpi.ruinas;

import com.almasb.fxgl.app.GameApplication;
import com.almasb.fxgl.app.GameSettings;
import com.almasb.fxgl.entity.SpawnData;
import javafx.scene.image.ImageView;
import pt.aepombal.tpi.ruinas.componentes.ComponenteLutador;
import pt.aepombal.tpi.ruinas.componentes.ComportamentoOponente;
import pt.aepombal.tpi.ruinas.componentes.VistaLutador;
import pt.aepombal.tpi.ruinas.logica.GestorCombate;
import pt.aepombal.tpi.ruinas.modelo.*;

import java.nio.file.Path;
import java.util.Map;

/** Motor real: escolha na fábrica, combate com placeholders e troca sem reiniciar. */
public final class PersonagensCombateTeste extends GameApplication {
    @Override
    protected void initSettings(GameSettings settings) {
        settings.setWidth(960);
        settings.setHeight(560);
        settings.setTitle("Verificação de personagens");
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
            verificarAtaquesPartilhados();
            ConfiguracaoPartida.ATUAL.selecionarPersonagem(0, Personagem.LUTADOR_02);
            ConfiguracaoPartida.ATUAL.selecionarPersonagem(1, Personagem.LUTADOR_01);
            var gestor = new GestorCombate(Path.of("target", "unused-character-records.csv"),
                    new ProgressoCombate(), true, Arena.ATRIO);
            var factory = new FabricaEntidades(gestor);
            var painel = new PainelAtrio(gestor, VistaArena.criar(Arena.ATRIO, 960, 560));
            var p1 = factory.criarLutador(new SpawnData(300, ComponenteLutador.CHAO_Y)
                    .put("lado", LadoLutador.JOGADOR)).getComponent(ComponenteLutador.class);
            var p2 = factory.criarLutador(new SpawnData(380, ComponenteLutador.CHAO_Y)
                    .put("lado", LadoLutador.OPONENTE)).getComponent(ComponenteLutador.class);
            check(p1.personagem() == Personagem.LUTADOR_02 && p2.personagem() == Personagem.LUTADOR_01,
                    "A fábrica deve usar as escolhas dos dois lados");
            p1.atacar(AcaoCombate.LP);
            var jab = RepositorioFrames.combate(Personagem.LUTADOR_02).get(AcaoCombate.LP);
            int poseAtiva = 0;
            while (!jab.frame(poseAtiva).temHitbox()) {
                var preparacao = jab.frame(poseAtiva++);
                for (int tick = 0; tick < preparacao.duracaoFrames(); tick++) {
                    check(p1.frameAtual() == preparacao && p2.vida() == 10000,
                            "A preparação do jab deve percorrer as poses sem contacto");
                    gestor.atualizar(1.0 / 60);
                }
            }
            check(p2.vida() == 10000, "O jab não acerta antes da extensão do braço");
            gestor.atualizar(1.0 / 60);
            check(p2.vida() == 9700 && p1.frameAtual() == jab.frame(poseAtiva),
                    "O primeiro contacto congela a pose ativa e aplica o dano uma vez");
            painel.onUpdate(1.0 / 60);
            check(painel.vista().getAccessibleText().contains("ACERTO · P1  ·  300 DE DANO"),
                    "O monitor anuncia o acerto e o dano aplicado");
            painel.onUpdate(2.5);
            check(painel.vista().getAccessibleText().contains("PARTIDA EM CURSO"),
                    "A transmissão regressa à vista normal após o destaque");
            for (int i = 0; i < 3; i++) {
                gestor.atualizar(1.0 / 60);
                check(p1.frameAtual() == jab.frame(poseAtiva), "Soco leve deve congelar três passos completos");
            }
            gestor.atualizar(1.0 / 60);
            check(p1.frameAtual() == jab.frame(poseAtiva + 1) && p2.vida() == 9700,
                    "A animação deve retomar após a pausa sem aplicar dano novamente");
            int vida = p1.vida();
            var acao = p1.acao();
            var atingiu = p1.acertoRegistado();
            var hitboxes = p1.caixasNoMundo(TipoCaixa.HIT);
            var recuperacao = p1.framesRecuperacaoRestantes();
            double x = p1.getEntity().getX(), y = p1.getEntity().getY();
            gestor.trocarPersonagem(LadoLutador.JOGADOR, Personagem.LUTADOR_01);
            gestor.trocarPersonagem(LadoLutador.OPONENTE, Personagem.LUTADOR_02);
            check(p1.personagem() == Personagem.LUTADOR_01 && p2.personagem() == Personagem.LUTADOR_02,
                    "Troca nos dois lados");
            check(p1.vida() == vida && p1.acao() == acao && p1.acertoRegistado() == atingiu
                    && p1.getEntity().getX() == x && p1.getEntity().getY() == y,
                    "Trocar não pode reiniciar a vida, estado, frame ou posição");
            check(p1.framesRecuperacaoRestantes() == recuperacao && p1.caixasNoMundo(TipoCaixa.HIT).equals(hitboxes),
                    "Trocar durante o ataque conserva o tick e a hitbox comum");

            var vista = new VistaLutador(LadoLutador.JOGADOR, Personagem.LUTADOR_02);
            var image = (ImageView) vista.getChildren().getLast();
            vista.mostrar(AcaoCombate.IDLE, 0);
            var idle = image.getImage();
            var original = new VistaLutador(LadoLutador.JOGADOR, Personagem.LUTADOR_01);
            var originalImage = (ImageView) original.getChildren().getLast();
            for (var action : AcaoCombate.values()) {
                original.mostrar(action, 0);
                vista.mostrar(action, 0);
                check(image.getImage() != originalImage.getImage(), "Não pode usar imagens do outro lutador: " + action);
                if (action != AcaoCombate.IDLE && action != AcaoCombate.STANCE) {
                    check(image.getImage() != idle, "Deve usar o movimento próprio disponível: " + action);
                }
            }
            vista.mostrar(AcaoCombate.GUARD, 3);
            var guarda = image.getImage();
            vista.mostrar(AcaoCombate.MP, 0);
            check(image.getImage() != guarda, "MP deve usar a sequência própria");
            vista.mostrar(AcaoCombate.STANCE, 0);
            check(image.getImage() != idle, "Stance deve usar a sequência própria");
            vista.mostrar(AcaoCombate.LOW_BLOCK, 0);
            var lowStart = image.getImage();
            vista.mostrar(AcaoCombate.LOW_BLOCK, 4);
            check(image.getImage() != lowStart, "Cada pose da guarda baixa deve ter a sua própria imagem");
            vista.olharPara(-1);
            vista.definirPersonagem(Personagem.LUTADOR_01);
            check(image.getImage() != guarda && image.localToParent(1, 0).getX() < image.localToParent(0, 0).getX(), "Troca preserva orientação");
            for (int i = 0; i < 90; i++) gestor.atualizar(1.0 / 60);
            p2.getEntity().setX(760);
            var vistaJogador = (VistaLutador) p2.getEntity().getViewComponent().getChildren().getLast();
            var imagemJogador = (ImageView) vistaJogador.getChildren().getLast();
            vista.definirPersonagem(Personagem.LUTADOR_02);
            p2.definirBaixo(true);
            for (var botao : new AcaoCombate[]{AcaoCombate.LP, AcaoCombate.MP, AcaoCombate.HP,
                    AcaoCombate.LK, AcaoCombate.MK, AcaoCombate.HK, AcaoCombate.ANTI_AIR_CROUCH_MP}) {
                p2.moverParaTras();
                check(p2.acao() == AcaoCombate.LOW_BLOCK, "Baixo e trás devem manter a guarda baixa");
                p2.atacar(botao);
                var golpe = botao.agachado();
                vista.mostrar(golpe, 0);
                check(p2.acao() == golpe && imagemJogador.getImage() == image.getImage(),
                        "O ataque tem de apresentar a primeira pose agachada imediatamente: " + golpe);
                int ticks = 0;
                while (p2.acao() == golpe && ticks++ < 200) gestor.atualizar(1.0 / 60);
                vista.mostrar(AcaoCombate.LOW_BLOCK, RepositorioFrames.poses(vista.personagem()).get(AcaoCombate.LOW_BLOCK).frames().size() - 1);
                check(p2.acao() == AcaoCombate.LOW_BLOCK && imagemJogador.getImage() == image.getImage(),
                        "O fim do ataque deve entrar diretamente na guarda baixa sustentada: " + golpe);
                for (int i = 0; i < 15; i++) gestor.atualizar(1.0 / 60);
                p2.parar();
                vista.mostrar(AcaoCombate.CROUCH, RepositorioFrames.poses(vista.personagem()).get(AcaoCombate.CROUCH).frames().size() - 1);
                check(p2.acao() == AcaoCombate.CROUCH && imagemJogador.getImage() == image.getImage(),
                        "Largar trás mantendo baixo deve conservar a postura agachada");
            }
            p2.definirBaixo(false);
            var poses = RepositorioFrames.combate(Personagem.LUTADOR_02);
            int duracaoJab = poses.get(AcaoCombate.LP).frames().stream().mapToInt(FrameCombate::duracaoFrames).sum();
            p2.atacar(AcaoCombate.LP);
            for (int i = 0; i < duracaoJab + 4; i++) {
                check(p2.acao() == AcaoCombate.LP, "Falhar mantém o golpe durante toda a recuperação");
                p2.atacar(AcaoCombate.LP);
                p2.atacar(AcaoCombate.MP);
                gestor.atualizar(1.0 / 60);
            }
            check(!p2.acao().eAtaque() && p1.vida() == vida,
                    "As pressões repetidas durante um jab falhado não ficam na fila");

            p2.getEntity().setX(p1.getEntity().getX() + 80);
            p1.definirBaixo(true);
            p1.moverParaTras();
            p2.atacar(AcaoCombate.LP);
            avancarAteContacto(gestor, p2);
            check(p1.vida() == vida && p1.guarda() < 100, "O jab deve tocar na guarda");
            painel.onUpdate(1.0 / 60);
            check(painel.vista().getAccessibleText().contains("BLOQUEIO · P1 DEFENDEU"),
                    "O monitor anuncia quem bloqueou");
            for (int i = 0; i < 45 && p2.acao() == AcaoCombate.LP; i++) {
                p2.atacar(AcaoCombate.LP);
                p2.atacar(AcaoCombate.LK);
                p2.atacar(AcaoCombate.MP);
                gestor.atualizar(1.0 / 60);
            }
            check(!p2.acao().eAtaque(), "A guarda não pode abrir um cancelamento nem deixar um golpe na fila");
            p1.parar();
            p1.definirBaixo(false);
            p2.getEntity().setX(p1.getEntity().getX() + 80);
            p2.atacar(AcaoCombate.LP);
            avancarAteContacto(gestor, p2);
            check(p1.vida() < vida, "O primeiro toque fresco depois da recuperação deve acertar");
            p2.atacar(AcaoCombate.LP);
            for (int i = 0; i < 9; i++) gestor.atualizar(1.0 / 60);
            check(p2.acao() == AcaoCombate.LP && p2.frameAtual() != poses.get(AcaoCombate.LP).frame(0),
                    "Mesmo após um acerto, repetir o botão não pode reiniciar o jab");

            for (int i = 0; i < 34 && p2.framesRecuperacaoRestantes() >= 4; i++) gestor.atualizar(1.0 / 60);
            check(p2.acao() == AcaoCombate.LP && p2.framesRecuperacaoRestantes() == 3,
                    "O fim da recuperação abre a janela de encadeamento após acerto");
            p2.atacar(AcaoCombate.MP);
            for (int i = 0; i < 4; i++) gestor.atualizar(1.0 / 60);
            check(p2.acao() == AcaoCombate.MP && p2.frameAtual() == poses.get(AcaoCombate.MP).frame(0),
                    "O ataque guardado começa logo após a última pose da recuperação");
            check(imagemJogador.getViewport() == null && !p2.frameAtual().temHitbox(),
                    "LP para MP apresenta a pose de preparação da nova ação");
            gestor.atualizar(1.0 / 60);
            check(imagemJogador.getViewport() == null && p2.frameAtual() == poses.get(AcaoCombate.MP).frame(1),
                    "O relógio avança diretamente para a segunda pose");
            gestor.atualizar(1.0 / 60);
            check(imagemJogador.getViewport() == null && p2.frameAtual() == poses.get(AcaoCombate.MP).frame(2),
                    "O encadeamento conserva o relógio do golpe");
            for (int i = 0; i < 45; i++) gestor.atualizar(1.0 / 60);
            p2.saltar(0);
            for (int i = 0; i < 7; i++) gestor.atualizar(1.0 / 60);
            p2.atacar(AcaoCombate.HK);
            check(p2.acao() == AcaoCombate.AIR_HK && imagemJogador.getViewport() == null,
                    "O ataque aéreo começa diretamente na primeira pose");
            for (int i = 0; i < 50; i++) gestor.atualizar(1.0 / 60);
            // O jogador que encosta à parede tem de absorver a sobreposição apenas uma vez.
            p1.getEntity().setX(12);
            p2.getEntity().setX(15);
            gestor.processarEmpurrao(p1);
            double separado = p2.getEntity().getX();
            check(p1.getEntity().getX() == 12 && separado > 15, "Colisão no canto");
            gestor.processarEmpurrao(p1);
            check(Math.abs(p2.getEntity().getX() - separado) < 1e-6,
                    "As caixas em contacto não devem provocar pequenos saltos de posição");
            verificarCancelamentoLeve(gestor, p1, p2);
            verificarReacaoDaCpu(gestor, p1, p2);
            gestor.lutadorDerrotado(p2);
            painel.onUpdate(2.5);
            check(painel.vista().getAccessibleText().contains("K.O. · P1 VENCEU"),
                    "O anúncio final fica no monitor");
            p1.getEntity().removeComponent(ComponenteLutador.class);
            p2.getEntity().removeComponent(ComponenteLutador.class);
            gestor.reiniciarRelogio();
            System.out.println("REAL FXGL PASS: seleção, transições, anti-spam e punição da CPU");
            System.exit(0);
        } catch (Throwable error) {
            error.printStackTrace();
            System.exit(1);
        }
    }

    private static void verificarAtaquesPartilhados() {
        var referencia = RepositorioFrames.poses(Personagem.SINTRA);
        int ataques = 0;
        for (var acao : AcaoCombate.values()) {
            if (acao.eAtaque()) ataques++;
            for (var personagem : Personagem.values()) {
                var arte = RepositorioFrames.poses(personagem).get(acao);
                var combate = RepositorioFrames.combate(personagem).get(acao);
                if (!acao.eAtaque()) {
                    check(combate == arte, "Postura própria preservada: " + personagem + "/" + acao);
                    continue;
                }
                var origem = referencia.get(acao);
                check(combate.frames().size() == origem.frames().size(), "Número de poses de combate: " + acao);
                for (int i = 0; i < origem.frames().size(); i++) {
                    var esperado = origem.frame(i);
                    var atual = combate.frame(i);
                    check(esperado.duracaoFrames() == atual.duracaoFrames()
                            && esperado.caixasDoTipo(TipoCaixa.HIT).equals(atual.caixasDoTipo(TipoCaixa.HIT)),
                            "Tempo, hitbox e impacto iguais: " + personagem + "/" + acao + "/" + i);
                    if (personagem != Personagem.SINTRA) {
                        int pose = arte.planoVisualAtaque(arte.frames().size()).indice(combate, i, 0);
                        check(arte.frame(pose).caixasDoTipo(TipoCaixa.HURT).equals(atual.caixasDoTipo(TipoCaixa.HURT))
                                && arte.frame(pose).caixasDoTipo(TipoCaixa.PUSH).equals(atual.caixasDoTipo(TipoCaixa.PUSH)),
                                "Caixas do corpo mantêm-se próprias: " + personagem + "/" + acao + "/" + i);
                    }
                }
            }
        }
        check(ataques == 25, "Os 25 ataques devem ser partilhados");
    }

    private static void avancarAteContacto(GestorCombate gestor, ComponenteLutador atacante) {
        for (int i = 0; i < 45 && !atacante.acertoRegistado(); i++) gestor.atualizar(1.0 / 60);
        check(atacante.acertoRegistado(), "O golpe deve chegar ao adversário");
    }

    private static void verificarCancelamentoLeve(GestorCombate gestor, ComponenteLutador alvo,
                                                  ComponenteLutador atacante) {
        alvo.getEntity().setX(300);
        atacante.getEntity().setX(375);
        atacante.atacar(AcaoCombate.LP);
        avancarAteContacto(gestor, atacante);
        atacante.definirBaixo(true);
        atacante.atacar(AcaoCombate.LK);
        for (int i = 0; i < 6 && atacante.acao() == AcaoCombate.LP; i++) gestor.atualizar(1.0 / 60);
        check(atacante.acao() == AcaoCombate.CROUCH_LK, "O acerto confirma um cancelamento leve para outro golpe");
        atacante.getEntity().setX(alvo.getEntity().getX() + 70);
        avancarAteContacto(gestor, atacante);
        atacante.atacar(AcaoCombate.LP);
        for (int i = 0; i < 6; i++) gestor.atualizar(1.0 / 60);
        check(atacante.acao() == AcaoCombate.CROUCH_LK, "Um cancelamento leve não pode abrir outro imediato");
        for (int i = 0; i < 60; i++) gestor.atualizar(1.0 / 60);
        atacante.definirBaixo(false);
    }

    private static void verificarReacaoDaCpu(GestorCombate gestor, ComponenteLutador jogador, ComponenteLutador cpu) {
        var comportamento = new ComportamentoOponente(gestor, Dificuldade.NIVEL_8) {
            @Override protected void decidir(ComponenteLutador alvo) { }
        };
        cpu.getEntity().addComponent(comportamento);
        gestor.registarOponenteAutomatico(comportamento);
        jogador.getEntity().setX(300);
        cpu.getEntity().setX(650);
        int guardaAntes = cpu.guarda();
        int vidaAntes = cpu.vida();
        jogador.definirBaixo(true);
        jogador.atacar(AcaoCombate.MK);
        for (int i = 0; i < 60; i++) gestor.atualizar(1.0 / 60);
        check(cpu.vida() == vidaAntes && cpu.guarda() >= guardaAntes,
                "Um golpe observado fora de alcance não deve obrigar a defender");

        cpu.getEntity().setX(370);
        int vidaCpu = cpu.vida();
        int vidaJogador = jogador.vida();
        jogador.atacar(AcaoCombate.MK);
        avancarAteContacto(gestor, jogador);
        check(cpu.vida() == vidaCpu && cpu.guarda() < 100, "A CPU reage à repetição com guarda baixa");
        for (int i = 0; i < 45 && jogador.vida() == vidaJogador; i++) gestor.atualizar(1.0 / 60);
        check(jogador.vida() < vidaJogador, "A CPU deve acertar na recuperação do ataque repetido");

        for (int i = 0; i < 60; i++) gestor.atualizar(1.0 / 60);
        jogador.getEntity().setX(300);
        cpu.getEntity().setX(370);
        jogador.definirBaixo(false);
        jogador.saltar(0);
        vidaJogador = jogador.vida();
        boolean contraSalto = false;
        for (int i = 0; i < 50 && jogador.vida() == vidaJogador; i++) {
            gestor.atualizar(1.0 / 60);
            contraSalto |= cpu.acao() == AcaoCombate.ANTI_AIR_MP || cpu.acao() == AcaoCombate.ANTI_AIR_CROUCH_MP;
        }
        check(contraSalto && jogador.vida() < vidaJogador, "O nível 8 deve intercetar um salto dentro do alcance");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) { launch(args); }
}
