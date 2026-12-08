package br.edu.ifs.coletaseletiva.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

import static br.edu.ifs.coletaseletiva.config.OpenApiConfig.MOTIVO_DESCRICAO;
import static br.edu.ifs.coletaseletiva.config.OpenApiConfig.VERSAO_DESCRICAO;

/**
 * Corpo da conclusão do recolhimento (RF13, schema {@code ConclusaoEntrada}). O {@code @NotNull} no elemento da lista
 * evita que {@code [null]} passe pela validação e quebre o serviço (achado C-04 da auditoria). A data da conclusão e o
 * responsável não vêm daqui: a data é do servidor e o responsável sai do ator (ADR 0011).
 */
public record ConclusaoForm(
        @NotEmpty(message = "{conclusao.itens.obrigatorio}")
        @Schema(description = "Quantidade efetivamente recolhida de **cada** item da solicitação, uma vez cada. Ao menos uma quantidade precisa ser positiva.")
        List<@NotNull(message = "{conclusao.item.nulo}") @Valid ItemConclusaoForm> itens,

        @NotNull(message = "{solicitacao.versao.obrigatoria}")
        @Min(value = 0, message = "{solicitacao.versao.minimo}")
        @Schema(description = VERSAO_DESCRICAO, example = "2")
        Integer versao,

        @NotBlank(message = "{motivo.obrigatorio}")
        @Size(max = 500, message = "{motivo.tamanho-maximo}")
        @Schema(description = MOTIVO_DESCRICAO, example = "Materiais recebidos e conferidos")
        String motivo
) {

    public ConclusaoForm {
        motivo = motivo == null ? null : motivo.trim();
    }
}
