package br.edu.ifs.coletaseletiva.integracao;

import br.edu.ifs.coletaseletiva.entity.Historico;
import br.edu.ifs.coletaseletiva.repository.HistoricoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import static br.edu.ifs.coletaseletiva.integracao.CenarioSolicitacao.corpo;
import static br.edu.ifs.coletaseletiva.integracao.CenarioSolicitacao.item;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RN06: a mudança de situação e o histórico são uma única transação. Se a gravação do histórico falhar depois de a
 * solicitação já ter sido enviada ao banco com a nova situação, o rollback desfaz a mudança. Cada ação de situação
 * (agendamento do RF10, recusa do RF11 e as próximas) ganha aqui o seu caso.
 */
class TransicaoRollbackIntegracaoTest extends IntegracaoBase {

    @MockitoSpyBean
    private HistoricoRepository historicoRepository;

    private CenarioSolicitacao c;
    private int operador;
    private int solicitacao;

    @BeforeEach
    void cenario() throws Exception {
        c = new CenarioSolicitacao(mockMvc, jdbc);
        int maria = c.morador("maria@exemplo.com");
        int endereco = c.endereco(maria);
        int ponto = c.ponto("Ponto A", true, "ATIVO");
        int papel = c.material("Papel", "KG", "ATIVO");
        c.vincular(ponto, papel, null);
        operador = c.operador("op.a@exemplo.com", ponto, "ATIVO");
        solicitacao = CenarioSolicitacao.id(mockMvc.perform(post("/solicitacoes").header("X-Perfil", "MORADOR")
                        .header("X-Usuario-Id", String.valueOf(maria)).contentType(MediaType.APPLICATION_JSON)
                        .content(corpo(ponto, endereco, item(papel, "2"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        // A falha só é induzida depois da criação, que também grava histórico.
        doThrow(new IllegalStateException("falha induzida no histórico")).when(historicoRepository).save(any(Historico.class));
    }

    private ResultActions acao(String caminho, String corpo) throws Exception {
        return mockMvc.perform(post("/solicitacoes/" + solicitacao + "/" + caminho).header("X-Perfil", "OPERADOR")
                .header("X-Usuario-Id", String.valueOf(operador)).contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    private void nadaFoiGravado() {
        assertEquals("SOLICITADA", jdbc.queryForObject(
                "SELECT sol_tx_situacao FROM coleta.sol_solicitacao WHERE sol_nr_id = ?", String.class, solicitacao));
        assertNull(jdbc.queryForObject(
                "SELECT sol_dt_agendamento FROM coleta.sol_solicitacao WHERE sol_nr_id = ?", Object.class, solicitacao));
        assertEquals(0, jdbc.queryForObject(
                "SELECT sol_nr_versao FROM coleta.sol_solicitacao WHERE sol_nr_id = ?", Integer.class, solicitacao));
        assertEquals(1, c.contar("his_historico"));
    }

    @Test
    void rf10_falhaNaGravacaoDoHistoricoDesfazAMudancaDeSituacaoDoAgendamento() throws Exception {
        String dataHora = OffsetDateTime.now().plusDays(2).truncatedTo(ChronoUnit.SECONDS).toString();

        acao("agendamento", "{\"dataHora\": \"" + dataHora + "\", \"motivo\": \"Disponibilidade confirmada\", \"versao\": 0}")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.codigo").value("ERRO_INTERNO"));

        nadaFoiGravado();
    }

    @Test
    void rf11_falhaNaGravacaoDoHistoricoDesfazARecusa() throws Exception {
        acao("recusa", "{\"motivo\": \"Fora da área de atendimento\", \"versao\": 0}")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.codigo").value("ERRO_INTERNO"));

        nadaFoiGravado();
    }

    @Test
    void rf12_falhaNaGravacaoDoHistoricoDesfazOCancelamento() throws Exception {
        acao("cancelamento", "{\"motivo\": \"Não estarei em casa\", \"versao\": 0}")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.codigo").value("ERRO_INTERNO"));

        nadaFoiGravado();
    }

    @Test
    void rf13_falhaNaGravacaoDoHistoricoDesfazOInicio() throws Exception {
        jdbc.update("UPDATE coleta.sol_solicitacao SET sol_tx_situacao = 'AGENDADA' WHERE sol_nr_id = ?", solicitacao);

        acao("inicio", "{\"motivo\": \"Equipe no local\", \"versao\": 0}")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.codigo").value("ERRO_INTERNO"));

        assertEquals("AGENDADA", jdbc.queryForObject(
                "SELECT sol_tx_situacao FROM coleta.sol_solicitacao WHERE sol_nr_id = ?", String.class, solicitacao));
        assertEquals(0, jdbc.queryForObject(
                "SELECT sol_nr_versao FROM coleta.sol_solicitacao WHERE sol_nr_id = ?", Integer.class, solicitacao));
        assertEquals(1, c.contar("his_historico"));
    }

    /** A conclusão altera três coisas (situação, data e quantidades dos itens): a falha no histórico desfaz todas. */
    @Test
    void rf13_falhaNaGravacaoDoHistoricoDesfazAConclusaoInclusiveAsQuantidadesEfetivas() throws Exception {
        jdbc.update("UPDATE coleta.sol_solicitacao SET sol_tx_situacao = 'EM_RECOLHIMENTO' WHERE sol_nr_id = ?", solicitacao);
        int material = jdbc.queryForObject("SELECT mat_nr_id FROM coleta.iso_item_solicitacao WHERE sol_nr_id = ?",
                Integer.class, solicitacao);

        acao("conclusao", "{\"itens\": [{\"materialId\": " + material + ", \"quantidadeEfetiva\": 1.5}], \"motivo\": \"Materiais conferidos\", \"versao\": 0}")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.codigo").value("ERRO_INTERNO"));

        assertEquals("EM_RECOLHIMENTO", jdbc.queryForObject(
                "SELECT sol_tx_situacao FROM coleta.sol_solicitacao WHERE sol_nr_id = ?", String.class, solicitacao));
        assertNull(jdbc.queryForObject(
                "SELECT sol_dt_conclusao FROM coleta.sol_solicitacao WHERE sol_nr_id = ?", Object.class, solicitacao));
        assertNull(jdbc.queryForObject(
                "SELECT iso_nr_quantidade_efetiva FROM coleta.iso_item_solicitacao WHERE sol_nr_id = ?", Object.class, solicitacao));
        assertEquals(0, jdbc.queryForObject(
                "SELECT sol_nr_versao FROM coleta.sol_solicitacao WHERE sol_nr_id = ?", Integer.class, solicitacao));
        assertEquals(1, c.contar("his_historico"));
    }

    /** O reagendamento muda só a data: se o histórico falhar, a data marcada anterior continua valendo. */
    @Test
    void rf14_falhaNaGravacaoDoHistoricoDesfazOReagendamentoEMantemADataAnterior() throws Exception {
        OffsetDateTime marcada = OffsetDateTime.now(ZoneOffset.UTC).plusDays(1).truncatedTo(ChronoUnit.SECONDS);
        jdbc.update("UPDATE coleta.sol_solicitacao SET sol_tx_situacao = 'AGENDADA', sol_dt_agendamento = ? WHERE sol_nr_id = ?",
                marcada, solicitacao);
        String nova = OffsetDateTime.now(ZoneOffset.UTC).plusDays(5).truncatedTo(ChronoUnit.SECONDS).toString();

        acao("reagendamento", "{\"dataHora\": \"" + nova + "\", \"motivo\": \"Veículo em manutenção\", \"versao\": 0}")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.codigo").value("ERRO_INTERNO"));

        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM coleta.sol_solicitacao WHERE sol_nr_id = ? AND sol_dt_agendamento = ? AND sol_nr_versao = 0",
                Integer.class, solicitacao, marcada));
        assertEquals(1, c.contar("his_historico"));
    }

    /** A falha muda situação e data: se o histórico falhar, a solicitação continua EM_RECOLHIMENTO com a data anterior. */
    @Test
    void rf14_falhaNaGravacaoDoHistoricoDesfazORegistroDaTentativaSemSucesso() throws Exception {
        OffsetDateTime marcada = OffsetDateTime.now(ZoneOffset.UTC).plusDays(1).truncatedTo(ChronoUnit.SECONDS);
        jdbc.update("UPDATE coleta.sol_solicitacao SET sol_tx_situacao = 'EM_RECOLHIMENTO', sol_dt_agendamento = ? WHERE sol_nr_id = ?",
                marcada, solicitacao);
        String nova = OffsetDateTime.now(ZoneOffset.UTC).plusDays(5).truncatedTo(ChronoUnit.SECONDS).toString();

        acao("falha", "{\"motivo\": \"Morador ausente\", \"informacoesTentativa\": \"Portão fechado\", \"dataHora\": \""
                + nova + "\", \"versao\": 0}")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.codigo").value("ERRO_INTERNO"));

        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM coleta.sol_solicitacao WHERE sol_nr_id = ? AND sol_tx_situacao = 'EM_RECOLHIMENTO'"
                        + " AND sol_dt_agendamento = ? AND sol_nr_versao = 0", Integer.class, solicitacao, marcada));
        assertEquals(1, c.contar("his_historico"));
    }
}
