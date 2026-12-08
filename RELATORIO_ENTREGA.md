# Relatório de entrega do Sistema de Coleta Seletiva

Trabalho de Programação Web I do curso de Sistemas de Informação do Instituto Federal de Sergipe.

O sistema organiza pontos de coleta e materiais recicláveis e acompanha solicitações de recolhimento domiciliar. O visitante consulta o catálogo. O morador solicita e acompanha o atendimento. O operador atua nas solicitações do seu ponto. O administrador mantém os cadastros e consulta os indicadores.

[Enunciado e critérios de aceite](backend/docs/referencias/sistema_de_coleta_seletiva.md) · [Matriz de rastreabilidade](backend/docs/requirements/matriz-rastreabilidade.md) · [Protótipos de tela](frontend/docs/DESIGN_SYSTEM.md#wireframes-para-aprovação)

## Arquitetura

O backend é uma API REST em Java 21 com Spring Boot, Bean Validation e Spring Data JPA. Os controllers recebem e validam as entradas, os serviços aplicam as regras de negócio e os repositórios acessam o PostgreSQL. Formulários e DTOs definem as entradas e saídas da API. O Flyway aplica as migrações e o perfil `demo` carrega os dados fictícios.

A interface Flutter Web consome a API pelo Caddy e adapta a navegação para computador e celular. O catálogo é público. As áreas restritas usam a seleção de atores fictícios prevista no enunciado. O backend verifica o perfil, o proprietário da solicitação ou o ponto do operador conforme a operação.

[OpenAPI](backend/docs/api/openapi.yaml) · [Arquitetura do frontend](frontend/docs/ARQUITETURA_E_API.md) · [Identificação do ator](backend/docs/adr/0019-identificacao-do-ator.md)

## Modelo de dados

![Diagrama entidade-relacionamento do banco](backend/docs/diagramas/entidade-relacionamento-fisico/der-unificado.svg)

| Entidades | Relação e regra |
|---|---|
| Morador e endereço | Um morador tem vários endereços. Cada endereço pertence a um único morador e o e-mail normalizado do morador é único. |
| Ponto, material e material aceito | Um ponto aceita vários materiais e um material pode ser aceito em vários pontos. Cada par é único e pode ter observação e limite positivo. |
| Operador | Cada operador pertence a um ponto. Um ponto pode ter vários operadores. |
| Solicitação e item | A solicitação tem protocolo único, morador, ponto e cópia do endereço. Cada item tem material, cópia da unidade, quantidade estimada e quantidade efetiva quando concluído. O material aparece uma vez por solicitação. |
| Histórico | Cada evento pertence à solicitação e registra situações, data com fuso, responsável e justificativa informada pelo ator em cada transição. O responsável é um morador ou um operador. |

[Modelo em DBML](backend/docs/diagramas/entidade-relacionamento-fisico/der-unificado.dbml) · [Migrações Flyway](backend/src/main/resources/db/migration)

## Decisões de projeto

| Decisão | Efeito no sistema |
|---|---|
| Copiar endereço e unidade na solicitação | Alterações de cadastro posteriores preservam os dados usados no atendimento. [ADR 0008](backend/docs/adr/0008-copias-de-endereco-e-unidade-na-solicitacao.md) |
| Usar transação única e versão da solicitação | Pedido, itens e histórico são gravados atomicamente. Atualizações concorrentes da mesma versão produzem conflito. [ADR 0009](backend/docs/adr/0009-controle-de-concorrencia-otimista-e-transacao-unica.md) |
| Vincular cada operador a um ponto | O operador atua apenas nas solicitações do seu ponto. [ADR 0010](backend/docs/adr/0010-vinculo-1-n-entre-operador-e-ponto-de-coleta.md) |
| Bloquear a linha do ponto ao aplicar a RN05 | Criação e correção de pedidos são coordenadas com inativação do ponto e remoção de material aceito. [ADR 0024](backend/docs/adr/0024-bloqueio-pessimista-da-linha-do-ponto-para-a-rn05.md) |
| Definir a data dos indicadores pelo tipo de consulta | As contagens por situação usam a criação. O total recolhido usa a conclusão e a quantidade efetiva, com unidades agrupadas separadamente. [ADR 0014](backend/docs/adr/0014-datas-de-referencia-do-periodo-e-fuso-de-negocio.md) |
| Manter o contrato antes da implementação da API | O OpenAPI reúne endpoints, exemplos e respostas para orientar backend, frontend e testes. [ADR 0017](backend/docs/adr/0017-contrato-api-design-first.md) |

## Evidências dos testes

Os resultados abaixo correspondem às execuções registradas nas referências de cada linha.

| Verificação | Resultado registrado e evidência |
|---|---|
| API e banco | A matriz registra `./mvnw clean verify` com **548 testes e 0 falhas** no ciclo da RN05. A suíte cobre restrições, permissões, transições, concorrência e falhas de gravação. [Matriz de rastreabilidade](backend/docs/requirements/matriz-rastreabilidade.md#testes-obrigatórios-do-rnf08-e-onde-caem) |
| Rollback | A integração força erro durante a gravação do histórico e confere que a solicitação e seus itens não permanecem no banco. Há suíte equivalente para as transições. [Criação e histórico](backend/src/test/java/br/edu/ifs/coletaseletiva/integracao/SolicitacaoRollbackIntegracaoTest.java) · [Transições](backend/src/test/java/br/edu/ifs/coletaseletiva/integracao/TransicaoRollbackIntegracaoTest.java) |
| Frontend e API real | O roteiro registra **121 testes unitários e de widget** e **10 testes de integração HTTP** aprovados. As verificações no navegador incluem as larguras de **360 e 1366 px**. [Roteiro e evidências](frontend/docs/ROTEIRO_DEMONSTRACAO.md#evidências-executadas) |
| Desempenho da API | Com **1.000 solicitações**, o pior p95 geral reportado no k6 foi **10,44 ms**, para a meta de **2.000 ms**. O relatório descreve máquina, ferramenta, consultas e índices. [Relatório RNF04](backend/docs/desempenho/relatorio-rnf04.md) |

### Cenários de demonstração

| Cenário do enunciado | Evidência ou verificação |
|---|---|
| Cadastro e pesquisa | Cadastrar um ponto, vincular papel e plástico e consultá-lo por município e material. [Pesquisa de pontos](backend/src/test/java/br/edu/ifs/coletaseletiva/integracao/PontoColetaPesquisaIntegracaoTest.java) |
| Solicitação válida | Enviar dois itens e conferir protocolo, itens e histórico inicial. [Criação de solicitações](backend/src/test/java/br/edu/ifs/coletaseletiva/integracao/SolicitacaoIntegracaoTest.java) |
| Material incompatível | Conferir rejeição e ausência de gravação parcial. [Integração com a API](frontend/test_integracao/api_real_test.dart) |
| Agendamento inválido | Tentar data passada e conferir que a solicitação continua em `SOLICITADA`. [Agendamento](backend/src/test/java/br/edu/ifs/coletaseletiva/integracao/AgendamentoIntegracaoTest.java) |
| Execução completa | Agendar, iniciar e concluir, conferindo quantidades efetivas e histórico. Na apresentação, use a data marcada, como descreve o fluxo principal. O critério do RF13 exige que o pedido esteja `AGENDADA` para iniciar. A API também permite que o operador antecipe o início, comportamento coberto pelo teste. [Execução](backend/src/test/java/br/edu/ifs/coletaseletiva/integracao/ExecucaoIntegracaoTest.java) |
| Cancelamento e situação final | Cancelar e confirmar que ação incompatível com a situação final retorna conflito. [Cancelamento](backend/src/test/java/br/edu/ifs/coletaseletiva/integracao/CancelamentoIntegracaoTest.java) |
| Tentativa sem sucesso | Iniciar, registrar falha e agendar outra data preservando a tentativa. [Reagendamento](backend/src/test/java/br/edu/ifs/coletaseletiva/integracao/ReagendamentoIntegracaoTest.java) |
| Persistência e indicadores | A API reiniciada no perfil padrão, com o mesmo PostgreSQL, preservou uma solicitação com dois itens e histórico, a remoção de um vínculo e os indicadores separados por unidade. [Procedimento e evidência do reinício](frontend/docs/ROTEIRO_DEMONSTRACAO.md#persistência-e-indicadores-após-reiniciar-a-api) |

## Execução e apresentação

Conforme os READMEs, inicie o PostgreSQL, execute a API com o perfil `demo`, gere o build do Flutter Web e sirva-o com o Caddy. O roteiro identifica os atores fictícios e propõe a ordem das ações para demonstrar o fluxo.

[Executar o backend](backend/README.md#como-executar) · [Executar o frontend](frontend/README.md#executar-a-demonstração-build-release) · [Roteiro de demonstração](frontend/docs/ROTEIRO_DEMONSTRACAO.md)

### Participação e defesa oral

O README identifica Wilgner Gomes. O histórico usa as assinaturas `Wilgner` e `Wilgner S. Gomes` com o mesmo endereço de e-mail. Para verificar autoria e alterações a partir da raiz do repositório, use `git log --format=short --stat`. Cada integrante deve conseguir mostrar a parte do código que desenvolveu, explicar o requisito correspondente e apontar o teste que verifica a regra.

| Parte a explicar | Onde acompanhar o código |
|---|---|
| RF08 e RN01 · Solicitação com itens e material incompatível | Siga o formulário até o controller e o serviço. No serviço, mostre as verificações do ponto, dos materiais aceitos e das quantidades. [Formulário](frontend/lib/features/solicitacoes/ui/formulario_solicitacao.dart) · [Controller](backend/src/main/java/br/edu/ifs/coletaseletiva/controller/SolicitacaoController.java) · [Serviço](backend/src/main/java/br/edu/ifs/coletaseletiva/service/SolicitacaoService.java) |
| RF10–RF14 e RN06 · Mudança de situação | Mostre a validação do operador, a conferência da versão e a gravação do histórico na mesma transação. Explique o teste que força uma falha nessa gravação. [Transições](backend/src/main/java/br/edu/ifs/coletaseletiva/service/TransicaoSolicitacaoService.java) · [Teste de rollback](backend/src/test/java/br/edu/ifs/coletaseletiva/integracao/TransicaoRollbackIntegracaoTest.java) |
| RF15 · Indicadores | Mostre quais datas filtram as contagens e os totais. Explique como a consulta separa unidades e soma as quantidades efetivas dos pedidos concluídos. [Consulta do resumo](backend/src/main/java/br/edu/ifs/coletaseletiva/repository/ResumoGerencialRepository.java) · [Teste dos indicadores](backend/src/test/java/br/edu/ifs/coletaseletiva/integracao/ResumoGerencialIntegracaoTest.java) |
