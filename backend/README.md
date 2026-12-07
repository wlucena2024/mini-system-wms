# mini-system-wms

This project uses Quarkus, the Supersonic Subatomic Java Framework.

If you want to learn more about Quarkus, please visit its website: <https://quarkus.io/>.

## Running the application in dev mode

You can run your application in dev mode that enables live coding using:

```shell script
./mvnw quarkus:dev
```

> **_NOTE:_**  Quarkus now ships with a Dev UI, which is available in dev mode only at <http://localhost:8080/q/dev/>.

## Packaging and running the application

### Isolamento de dados por unidade

O PostgreSQL limita os dados operacionais ao armazém ou à loja autenticada. A migração `db/003-isolamento-por-unidade.sql` é obrigatória e deve rodar, após a criação das tabelas, com o usuário comum da aplicação, sem `SUPERUSER` ou `BYPASSRLS`.

Para atualizar um banco com registros operacionais, faça um backup e confirme a unidade proprietária do conjunto legado antes de executar a migração. O script atribui todos os dados operacionais anteriores ao ID informado e aborta se houver dados sem um proprietário informado.

```shell
psql -h <host> -U <usuario-da-aplicacao> -d <banco> -v unidade_legado=<id-confirmado> -f db/003-isolamento-por-unidade.sql
```

Em um banco novo e vazio, omita `-v unidade_legado=<id-confirmado>`. Depois da migração, inicie ou reinicie a versão atual do backend. Somente requisições operacionais com uma unidade autenticada podem consultar ou gravar dados dessas tabelas.

Para habilitar a redefinição de senhas em implantações com geração automática de esquema desativada, aplique também `db/004-troca-de-senha.sql` antes de iniciar o backend.

### Administração e segundo fator

Aplique `db/005-administracao-segura.sql` no banco antes de atualizar o backend. O histórico registra ações após a atualização e preserva a identificação da unidade mesmo quando ela é excluída. Senhas e códigos ficam fora do histórico.

Aplique `db/006-gestao-de-usuarios-da-unidade.sql` para habilitar a delegação operacional. A gestão fica limitada à unidade do supervisor; o titular pode delegar a operadores, que passam a administrar as contas operacionais comuns da unidade.

Aplique `db/007-permissoes-de-telas.sql` para configurar as telas de cada operador. As contas anteriores mantêm a configuração legada até serem revisadas. Nas novas contas, o supervisor titular ou o MASTER precisa selecionar as telas no cadastro. Uma alteração de acesso invalida a sessão anterior do operador.

No primeiro login MASTER após a atualização, cadastre a chave exibida em um aplicativo autenticador baseado em tempo. Após ativar, guarde os oito códigos de recuperação de uso único. Sessões MASTER anteriores à atualização precisam de um novo login.

Defina `WMS_MFA_KEY` como uma chave aleatória de pelo menos 32 caracteres e mantenha-a estável nas implantações. Sem essa configuração, a aplicação deriva a chave de cifra de `WMS_JWT_SECRET`. Perder a chave de cifra impede a leitura dos segredos previamente registrados.

### Homologação do MVP

A migração `db/037-inventario-cego.sql` acrescenta os dados da recontagem. A equipe vê as tarefas de inventário no coletor sem exibição dos saldos esperados. Se a primeira contagem divergir, outro usuário com acesso a estoque precisa registrar a recontagem antes que o supervisor aprove o ajuste. A aprovação usa a quantidade recontada e preserva as duas leituras.

Aplique `db/014-integridade-estoque-inventario.sql` após as migrações anteriores. O banco rejeita a migração se encontrar saldo físico abaixo da reserva. Investigue e reconcilie os produtos envolvidos antes de aplicar novamente. Em um banco de desenvolvimento vazio, a criação inicial das tabelas pelo Hibernate é uma etapa explícita com `WMS_DB_GENERATION=update`. Reinicie com `WMS_DB_GENERATION=none` e execute as migrações versionadas antes de testar.

Use a conta proprietária para migrar e a conta de execução para consultar e gravar. Conceda à conta de execução acesso às tabelas e sequências de que precisa, incluindo as que a migração 014 cria. Mantenha a conta de execução sem propriedade das tabelas, `SUPERUSER`, `BYPASSRLS` ou permissão para criar esquemas. Valide `GET /q/health/ready` antes de liberar tráfego.

Gere o frontend com `npm run build`. Em produção, o build usa a mesma origem do navegador por padrão. Sirva `frontend/dist` com HTTPS e fallback de navegação para `index.html`, encaminhando `/api/` ao Quarkus. Em hospedagens separadas, defina `VITE_API_BASE_URL` no build e `WMS_CORS_ORIGINS` no backend. No proxy, limite tentativas de login e reautorização e restrinja o OpenAPI e as rotas de monitoramento. Configure `WMS_DB_PASSWORD`, `WMS_JWT_SECRET` e `WMS_MFA_KEY` no ambiente de produção. No primeiro acesso, configure o MFA do MASTER com as credenciais de provisionamento.

Antes da migração, gere um backup em formato custom com `pg_dump -Fc` usando uma conta de backup que enxergue todas as unidades. Restaure com `pg_restore --exit-on-error` em outro banco. Compare quantidade de registros por unidade, confirme a presença das políticas e confira um saldo com o histórico de movimentações. Valide no celular o recebimento divergente, a repetição de uma requisição de leitura e a saída parcial, com dois operadores usando a mesma unidade.

### Preço de venda e custo de estoque

Após a migração 014, aplique `db/015-preco-venda-e-custo.sql`. O preço de venda existente continua no cadastro e os valores dos documentos antigos são preservados. Para saldos legados com notas confirmadas, a média ponderada das notas fornece a estimativa inicial. Um saldo sem histórico de custo permanece sem avaliação. Custos novos são informados por unidade base e atualizam a média ponderada pelo saldo físico na confirmação.

Ao reabrir uma nota com custo já rastreado, a entrada é revertida pelo custo da nota quando ainda não houve saída física posterior e a subtração preserva o saldo de custo. Se houve consumo ou o custo histórico não foi registrado na movimentação, o estorno retira a quantidade pelo custo médio disponível naquele momento. Os custos dos movimentos novos são gravados junto com o histórico.

### Checkout de volumes

Aplique `db/016-checkout-volumes.sql` depois da migração 015 e conceda à conta de execução acesso às novas tabelas e à sequência de volumes. O checkout é obrigatório no armazém. Na loja, fica disponível em **Configurações › Setup técnico › Estratégias › Expedição**. Pedidos que já têm volumes continuam a exigir a expedição por volumes mesmo se a opção da loja for desativada.

No coletor, conclua a separação, abra **Checkout**, crie um volume para cada embalagem física e confira os produtos dentro dele. O checkout só é concluído quando todos os produtos do pedido forem alocados e todos os volumes tiverem conteúdo. Imprima as etiquetas Code 39 e leia uma por volume na expedição. O mesmo código identifica o volume durante todo o fluxo. Reabrir o checkout ou a expedição invalida as leituras anteriores.

Depois da migração 016, aplique `db/017-checkout-caixas-e-expedicao.sql`. No modo automático, leia o GTIN da embalagem cadastrada para criar um volume por caixa fechada. A leitura da unidade base entra no volume de unidades soltas selecionado. Use **Transferir caixa do volume atual** para corrigir uma caixa já contabilizada junto com unidades soltas. A conclusão do checkout cria uma expedição pendente se o pedido ainda não tiver uma vinculada.

### Estratégias por unidade

A migração `db/018-fluxos-e-historico-de-estrategias.sql` registra o fluxo dos documentos existentes. Novos pedidos guardam o modo de saída e novos recebimentos guardam a exigência de conferência. A permissão **Estratégias** permite consultar e **Alterar estratégias** libera alterações em conjunto com a permissão de consulta. Conceda à conta de execução leitura e inserção na nova tabela de histórico e uso da sua sequência.

### Endereçamento e operações entre unidades

Aplique as migrações `023-enderecamento.sql` a `027-cargas.sql` em ordem antes de iniciar a versão. Em ambientes com papéis separados, conceda ao papel de execução acesso às novas tabelas e às sequências usadas nas inserções. As tabelas operacionais continuam protegidas por RLS. A transferência e seu histórico de recebimentos ficam visíveis às duas unidades participantes.

### Armazenagem, reposição interna e ondas

Aplique `db/038-armazenagem-reposicao-ondas.sql` depois da migração 037. Com papéis separados, conceda ao papel de execução `SELECT, INSERT, UPDATE` em `tarefa_armazenagem`, `onda_separacao` e `onda_separacao_pedido`, `SELECT, INSERT, UPDATE, DELETE` em `regra_reposicao_interna` e `USAGE` nas sequências de identidade das tabelas inseridas.

- **Estoque → Armazenagem** lista as tarefas abertas na confirmação do recebimento em um armazém. O supervisor escolhe o destino e o operador confirma a posição pela etiqueta no coletor. O estoque livre é movimentado de **Sem endereço** para a posição escolhida. Reabrir o recebimento encerra as tarefas ligadas à confirmação anterior.
- **Estoque → Reposição interna** configura o mínimo disponível de um SKU na sua posição de separação. O coletor sugere uma origem livre, prioriza a menor validade entre os lotes disponíveis e valida as etiquetas antes de movimentar.
- **Saída → Ondas de separação** permite ao supervisor selecionar de 2 a 40 pedidos e registrar a rota, a transportadora ou o horário de corte como critério. No coletor, o roteiro ordena as retiradas por posição e mantém a conferência de cada pedido. Cancelar uma onda libera seus pedidos para outro planejamento e conserva as leituras registradas.
- O coletor guarda a leitura pendente no navegador antes do envio, por conta e unidade, e usa a mesma chave idempotente quando reconecta. A operação orienta o operador a resolver a pendência antes de lançar a próxima leitura ou concluir a etapa.

### Movimentações entre posições e unidades

A migração `db/039-conciliacao-carregamento-rastreio.sql` adiciona a conferência de carregamento e o rastreio da transportadora. Para um papel separado de execução, conceda `SELECT, INSERT, DELETE` em `carga_volume_leitura`. Mantenha as permissões existentes nas tabelas de ondas, cargas, eventos e credenciais.

- Em **Estoque → Conciliação de estoque**, envie um CSV UTF-8 com `sku;saldo` ou `sku;lote;saldo`. Use saldos físicos inteiros da mesma unidade. No modelo com lote, deixe o lote em branco para comparar o total do SKU. É possível exportar as diferenças para revisão.
- Em **Coletor → Carregamento**, leia os volumes esperados e conclua a conferência. Cargas novas com volumes etiquetados exigem essa etapa antes da coleta. O romaneio fica no detalhe da carga. Cargas legadas adotam a conferência ao registrar a primeira leitura.
- Novas ondas exibem uma etiqueta Code 39 para cada caixa de separação. Imprima a etiqueta no painel da onda e leia-a junto com o produto no coletor.
- Para receber rastreio, gere uma credencial com escopo exclusivo **Rastreio**, vinculada à transportadora. Na carga, cadastre a mesma transportadora e o código de rastreio. O provedor ou seu adaptador envia `POST /api/{slug}/integracoes/v1/rastreamento/eventos` com `Authorization: Bearer` e `Idempotency-Key`. Envie o mesmo identificador externo em reenvios. A entrega exige coleta registrada. O histórico aparece na carga e na consulta dos pedidos vinculados. [Contrato OpenAPI](src/main/resources/integracao/swagger.json)

- **Estoque › Endereçamento** cadastra posições e transfere unidades livres. Entradas e saldos anteriores ficam em **Sem endereço** até a armazenagem. Reservas novas direcionam o coletor às posições com saldo. A confirmação da expedição consome as quantidades reservadas na posição. Contagens por posição usam a aprovação do inventário e verificam se a posição mudou desde a contagem.
- **Saída › Fila operacional** ordena pedidos por prioridade e prazo. O supervisor atribui tarefas a usuários com acesso à expedição e, quando necessário, função de separador ou conferente.
- **Estoque › Devoluções e avarias** mantém itens em quarentena até a decisão do supervisor. Avarias deixam o disponível ao entrar na quarentena. Devoluções ficam vinculadas a um pedido expedido e limitadas ao que foi enviado.
- **Estoque › Transferências** envia itens para destinos habilitados em **Administração geral › Transferências**. O vínculo é direcional. O destino recebe o mesmo SKU em parcelas e pode encerrar diferenças mediante justificativa.
- **Saída › Cargas e entregas** agrupa expedições concluídas e registra coleta, entrega e ocorrências. Os eventos são registrados na própria operação. O tracking dos expedidos abre a carga vinculada.
- A migração `db/040-pendencias-transporte.sql` acrescenta datas previstas de coleta e entrega. A fila separa expedições sem carga, cargas preparadas e cargas coletadas. Coletas e entregas em aberto entram na Central de Alertas a partir do dia seguinte à data prevista, quando ela foi informada.

### Metas mensais por área

Aplique `db/041-metas-dashboard.sql` após a migração 040. Em **Dashboard › Metas por área**, acompanhe pedidos, recebimento, separação, conferência, expedição, estoque, transporte e financeiro. O progresso é calculado com os registros da unidade no mês escolhido. O gráfico compara o realizado ao ritmo planejado, que distribui a meta pelos dias corridos do mês.

Usuários com acesso ao Dashboard podem consultar as metas. O supervisor titular e o supervisor delegado podem defini-las ou alterá-las. Com um papel separado de execução no PostgreSQL, conceda `SELECT, INSERT, UPDATE` em `meta_dashboard`.

### Configuração de menus, tratativas e demonstração

Aplique as migrações de `042-personalizacao-menu.sql` até `045-unidade-demonstracao.sql` em ordem. Para papéis separados no PostgreSQL, conceda `SELECT, INSERT, UPDATE` em `menu_unidade` e `menu_autorizacao` e `SELECT, INSERT` em `alerta_tratativa` e `demonstracao_cenario`.

- **Configurações › Personalizar menus** permite ao Supervisor titular criar e ordenar grupos, mover telas, ocultar itens e fixar atalhos. A confirmação da própria senha libera o editor por dez minutos. A configuração é da unidade, e cada acesso respeita as permissões da conta.
- **Central de Alertas › Tratar alerta** permite à supervisão atribuir a pendência a um usuário ativo com acesso ao alerta. O responsável registra o andamento. A fila mostra o prazo e preserva o histórico. A regularização operacional continua sendo registrada pelo fluxo de origem.
- **Dashboard › Metas por área › Fechar mês** guarda a meta e a série do mês encerrado. Resultados abaixo da meta exigem justificativa. A tela compara com até seis meses anteriores fechados.
- **Administração › Armazéns e lojas › Criar unidade de demonstração** entrega um login e uma senha temporária. Após o primeiro acesso, abra **Roteiro de demonstração › Preparar cenário**. O roteiro acompanha o recebimento, a armazenagem, a separação, o checkout, a expedição e a entrega. A unidade usa estoque próprio e bloqueia integrações e vínculos de transferência.

### Portaria, rastreio e portal do cliente

Aplique as migrações de `046-rastreio-sequencial.sql` até `049-portal-cliente-devolucoes.sql` em ordem.

## Licenças de usuário e caixa

Aplique `db/050-licencas-e-caixa.sql` antes de iniciar esta versão do backend. A migração preserva uma vaga para cada usuário que já ocupa licença, com mínimo de uma por unidade. Uma unidade nova começa com a vaga do supervisor. Uma conta inativada libera a vaga. Contas suspensas continuam ocupando vaga até serem inativadas.

O administrador ajusta a quantidade contratada em **Administração → Unidades → Usuários** e define o preço em **Administração → Licenças**. O preço é em reais por vaga adicional, em compra avulsa. Supervisor titular ou delegado pode emitir a cobrança em **Configurações → Usuários**. A unidade de demonstração não emite cobranças.

| Variável do backend | Valor |
| --- | --- |
| `WMS_ASAAS_API_KEY` | Chave da conta Asaas que recebe as cobranças do PonteWMS |
| `WMS_ASAAS_WEBHOOK_TOKEN` | Token exclusivo do webhook, com pelo menos 32 caracteres, diferente da chave da API |
| `WMS_ASAAS_SANDBOX` | `true` para homologação, valor padrão. Use `false` com a conta e o banco de produção |
| `WMS_ASAAS_PIX_CORPORATIVO` | Chave de repasse para a conta corporativa no formato `TIPO:chave` |
| `WMS_ASAAS_PIX_PESSOAL` | Chave de repasse para a conta pessoal no formato `TIPO:chave` |

Os tipos de chave aceitos são `CPF`, `CNPJ`, `EMAIL`, `PHONE` e `EVP`. Mantenha as credenciais e as chaves apenas no ambiente do backend. Use um banco separado em homologação.

Configure no Asaas um webhook público HTTPS em `/api/webhooks/asaas` com o token acima. Habilite eventos de cobrança, incluindo `PAYMENT_RECEIVED` e `PAYMENT_REFUNDED`, e de transferência, incluindo `TRANSFER_DONE`, `TRANSFER_FAILED` e `TRANSFER_CANCELLED`. A liberação ocorre quando o Asaas informa `RECEIVED`. A consulta manual também verifica o estado diretamente no Asaas. Um estorno devolve as vagas ao limite anterior se houver vagas livres suficientes. Se elas estiverem em uso, a compra fica pendente de ajuste. Após liberar as vagas, consulte a compra novamente.

O caixa consulta o saldo disponível da conta Asaas. Para repassar, o administrador escolhe um dos destinos configurados e confirma o valor com a senha. A conta Asaas precisa estar habilitada para transferências Pix. Se um envio ficar em conciliação, use **Consultar repasse** e confira a situação no Asaas antes de reenviar. [Cobranças Pix no Asaas](https://docs.asaas.com/docs/cobrancas-via-pix) · [Transferências Pix no Asaas](https://docs.asaas.com/docs/transferencia-para-contas-de-outra-instituicao-pix-ted)

- Em **Estratégias › Expedição › Rastreio sequencial**, ajuste prefixo, próximo número e mínimo de dígitos. A configuração inicial gera códigos como `PW-000001` para cargas novas com o campo de rastreio em branco. Quando uma transportadora fornece seu código, ele pode ser informado diretamente no preparo. Uma troca posterior segue as regras de vínculo com o histórico externo.
- Em **Portaria › Agenda de docas**, o titular cadastra as docas. Quem tem acesso à tela agenda recebimentos previstos ou cargas preparadas e registra chegada, início da operação e saída do veículo.
- No detalhe de uma carga entregue, registre **Comprovantes de entrega** por pedido. O comprovante guarda o nome do recebedor, a data e a hora e um arquivo PDF, JPEG ou PNG de até 4 MB.
- Em **Cadastro de Dados Mestres › Clientes › Acesso ao portal**, o titular gera um link válido por 30 dias. O link pode ser revogado ou substituído. O portal consulta os pedidos vinculados ao cadastro do cliente e permite baixar os próprios comprovantes e solicitar devolução.
- Em **Devoluções e avarias › Solicitações de devolução**, o titular aprova ou recusa os pedidos. No recebimento, a equipe informa os lotes quando necessário e registra os itens em quarentena pelo fluxo existente.

Com papéis separados no PostgreSQL, conceda `SELECT, INSERT, UPDATE` em `estrategia_rastreio`, `agenda_doca`, `comprovante_entrega` e `solicitacao_devolucao`, `SELECT, INSERT` em `doca_operacional` e `solicitacao_devolucao_item`, e `SELECT, INSERT, UPDATE, DELETE` em `portal_cliente_acesso`. Conceda também `USAGE` nas sequências de identidade de `doca_operacional`, `agenda_doca` e `solicitacao_devolucao`.

`GET /q/health/ready` verifica o esquema e as proteções de acesso. A API operacional responde HTTP 503 quando o banco está indisponível ou o esquema exigido ainda não foi aplicado.

### Controle de lote e validade

Aplique `db/028-lotes-validade.sql` e `db/029-operacoes-por-lote.sql` em ordem após a migração 027. Quando o papel de execução for separado, conceda acesso às tabelas `lote_estoque`, `saldo_lote`, `reserva_lote` e `movimento_lote` e uso às sequências das tabelas que geram IDs. As tabelas usam isolamento por unidade via RLS.

No cadastro do produto, ative **Controlar lote e validade** com os saldos físico e reservado zerados. A entrada passa a exigir lote e validade por item. A separação confirma o lote reservado no coletor. A reserva usa primeiro o lote válido com vencimento mais próximo, e a expedição bloqueia lotes que venceram após a reserva.

Em **Estoque › Lotes e validade**, acompanhe os saldos e o histórico, mova quantidades livres entre posições e faça baixas com perfil de supervisor.

- **Inventário** permite contar um lote em uma posição já cadastrada, inclusive com saldo zerado. A aprovação confere se houve movimentos desde a contagem e protege as unidades reservadas.
- **Devoluções e avarias** mantém o lote em quarentena. A devolução fica limitada à quantidade expedida daquele lote e entra em **Sem endereço** depois da reintegração. A avaria sai do saldo livre da posição e volta à mesma posição se for reintegrada. Lotes vencidos podem ser baixados, e a reintegração exige validade vigente.
- **Transferências** envia um lote e posição por registro. O destino precisa ter o mesmo SKU cadastrado com controle de lote ativo e confirmar o código em cada recebimento parcial. O destino conserva a validade registrada na origem e recebe em **Sem endereço**. Se a validade vencer durante o trânsito, o recebimento registra o saldo físico. A reserva e a expedição continuam bloqueadas para aquele lote.

### URLs por unidade

Aplique `db/030-slug-unidades.sql` depois da migração 029. A migração preenche o slug das unidades existentes com um nome derivado do cadastro e o ID da unidade. No cadastro de uma nova unidade, informe o slug ou deixe o WMS gerá-lo. O slug é único e permanente.

Para a unidade `loja-centro`, use `/loja-centro/login` no navegador, `/api/loja-centro/pedidos` na API operacional e `/api/loja-centro/integracoes/v1` na API de integração. O contrato OpenAPI desta unidade fica em `/api/loja-centro/integracoes/v1/swagger.json`. As rotas administrativas continuam em `/admin` e `/api/admin`.

As rotas antigas da API continuam disponíveis para integrações existentes. Links operacionais antigos abertos no navegador são direcionados para a URL da unidade autenticada. No proxy, encaminhe todo o prefixo `/api/` ao Quarkus e use o fallback de SPA para as rotas do navegador.

### Cadastro de Dados Mestres

Aplique `db/031-dados-mestres.sql` depois da migração 030. Se o banco usar um papel de execução separado, conceda `SELECT, INSERT, UPDATE` em `entidade_mestre` e `USAGE` em `entidade_mestre_id_seq`.

O menu **Cadastro de Dados Mestres** contém Clientes, Fornecedores e Transportadoras. Uma entidade pode aparecer nas três páginas conforme os papéis atribuídos. CPF ou CNPJ é opcional e, quando informado, deve ser válido e único na unidade. Cadastros inativos ficam no histórico e saem das opções para novos vínculos. Supervisores podem delegar a permissão **Cadastro de Dados Mestres** aos operadores.

Em pedidos, recebimentos, expedições e cargas, selecione um cadastro ou informe o nome. Ao selecionar, o documento armazena o ID e o nome usado na operação. Documentos antigos conservam o texto original.

Na API de integração, use `/api/{slug}/integracoes/v1/dados-mestres`. As consultas usam o escopo `DADOS_MESTRES_LEITURA`, e a criação e atualização usam `DADOS_MESTRES_ESCRITA` com `Idempotency-Key`. Informe `clienteId` no pedido, `fornecedorId` no recebimento ou `transportadoraId` na expedição com os escopos operacionais de cada rota. O Swagger da unidade traz os detalhes e exemplos. Os logs dos endpoints de dados mestres registram o resultado da operação sem copiar o corpo com dados de contato.

### Recebimentos previstos

Aplique `db/032-recebimentos-previstos.sql` após a migração 031. Para papéis separados, conceda `SELECT, INSERT, UPDATE` em `previsao_recebimento`, `SELECT, INSERT` em `previsao_recebimento_item`, `SELECT` nas visões `previsao_recebimento_saldo` e `previsao_recebimento_totais` e `USAGE` em `previsao_recebimento_id_seq`.

Em **Entrada › Recebimentos previstos**, cadastre fornecedor, referência e data esperada, além das quantidades por SKU. O operador pode iniciar uma nota pela previsão ou vinculá-la ao editar uma nota em rascunho. A previsão acompanha entregas parciais e soma somente as quantidades físicas das notas confirmadas. O saldo pendente e o excedente são calculados separadamente por SKU. Enquanto a previsão estiver aberta, reabrir uma nota vinculada retira suas quantidades do realizado até uma nova confirmação.

A Central de Alertas sinaliza previsões vencidas com saldo pendente e entradas excedentes ou com SKUs fora da previsão. O supervisor pode cancelar uma previsão sem mercadoria recebida ou encerrar uma entrega parcial ou divergente com justificativa. Previsões canceladas ou encerradas bloqueiam novas entradas vinculadas.

A API `/api/{slug}/integracoes/v1/recebimentos/previsoes` permite consultar e criar previsões com o escopo `RECEBIMENTOS`. Use `Idempotency-Key` no cadastro e envie `previsaoId` na criação da nota para fazer o vínculo. O Swagger da unidade traz os exemplos.

### Reposição, inventário cíclico e alertas de validade

Aplique `db/033-planejamento-estoque.sql` após a migração 032. Para um papel de execução separado, conceda `SELECT, INSERT, UPDATE` em `ciclo_inventario` e `USAGE` em `ciclo_inventario_id_seq`.

**Estoque › Reposição de estoque** compara o mesmo SKU entre unidades ligadas por transferências ativas. Considera o mínimo da origem, a falta no destino e as unidades a caminho. Para produtos controlados, considera o saldo livre de lotes válidos. Sugestões de envio podem preencher o formulário de transferência. Para produtos controlados, confirme um lote por envio. Sugestões de recebimento indicam de qual unidade deve partir o envio.

**Estoque › Inventário cíclico** permite ao supervisor programar e atribuir contagens por SKU, posição ou lote. A aprovação usa o fluxo de inventário existente. Quando configurada, a próxima ocorrência é agendada a partir do maior valor entre o prazo original e o dia da aprovação. A acuracidade semanal é a proporção de contagens aprovadas sem diferença.

A Central de Alertas sinaliza saldos por lote com prazo de até 30 dias. Lotes vencidos aparecem como críticos. Cada alerta abre o saldo do lote na posição correspondente.

### Rastreabilidade e bloqueio de lotes

Aplique `db/034-rastreabilidade-lotes.sql` após a migração 033. Para um papel de execução separado, conceda `SELECT, INSERT` em `decisao_lote` e `USAGE` em `decisao_lote_id_seq`.

Em Estoque → Rastreabilidade de lotes, pesquise por SKU ou código do lote. O detalhe mostra posições, reservas, recebimentos, pedidos que consumiram o lote e transferências entre unidades. Supervisores registram bloqueios e liberações com motivo obrigatório. O histórico registra a decisão, o operador e a data.

O bloqueio vale para todas as posições do lote na unidade ativa. Exclui o saldo de novas reservas, vendas diretas e sugestões de reposição. Impede a saída por separação, confirmação de checkout, expedição, transferência e coleta de carga. As reservas existentes continuam no detalhe para tratamento, e a Central de Alertas sinaliza o bloqueio. Use o histórico das transferências para identificar as unidades que receberam o lote e registrar o bloqueio em cada unidade afetada.

A API operacional usa `GET /api/{slug}/lotes/rastreabilidade` com os filtros opcionais `sku`, `codigo`, `bloqueados` e `pagina`. Consulte o detalhe em `GET /api/{slug}/lotes/rastreabilidade/{id}`. Supervisores registram a decisão em `POST /api/{slug}/lotes/rastreabilidade/{id}/decidir` com `bloqueado` e `motivo`, com suporte ao cabeçalho `Idempotency-Key`.

### Realocação de reservas de lotes

Aplique `db/036-realocacao-reservas-lote.sql` após a migração 035. Para um papel de execução separado, conceda `SELECT, INSERT` em `realocacao_reserva_lote` e `USAGE` em `realocacao_reserva_lote_id_seq`.

Em **Estoque → Rastreabilidade de lotes**, abra um lote bloqueado ou vencido e selecione **Realocar** ao lado de um pedido com reserva ativa. A função exige perfil supervisor e acesso a Pedidos. A prévia mostra a quantidade afetada, o saldo elegível e a quantidade mínima. O saldo livre de lotes válidos e liberados é reservado em ordem de vencimento, inclusive quando a quantidade precisa ser dividida entre lotes ou posições.

O ajuste opcional reduz somente as unidades comprometidas pelo lote original. Ele exige motivo, preserva a quantidade originalmente solicitada e mantém o pedido com pelo menos uma unidade. Em pedidos faturados ou confirmados pelo ERP, mantenha a quantidade. Se já houver leituras ou volumes, devolva fisicamente os itens a suas posições e desfaça os volumes antes de confirmar. O sistema descarta os registros de preparo e devolve o pedido à separação para uma nova conferência. O histórico fica acessível em cada lote envolvido.

A prévia usa `GET /api/{slug}/lotes/rastreabilidade/{lote}/reservas/{pedido}/realocacao`. O `POST` na mesma rota recebe `quantidadeOrigem`, `quantidadeRealocada`, `versaoPreparo`, `devolucaoConfirmada` e `motivo`, com suporte a `Idempotency-Key`. Atualize a prévia se o pedido for alterado antes de confirmar. Consulte o histórico paginado em `GET /api/{slug}/lotes/rastreabilidade/{lote}/realocacoes`.

### Proteção de autenticação, reenvios e paginação

Aplique `db/035-protecao-autenticacao-e-listagens.sql` após a migração 034. Se a aplicação usa um papel separado, conceda `SELECT, INSERT, UPDATE, DELETE` em `limite_autenticacao` e `EXECUTE` em `pontewms_busca(text)`. O estado dos contadores é compartilhado pelo PostgreSQL e contém identificadores derivados com HMAC, sem logins ou endereços em texto.

O login operacional e administrativo compartilha os limites de 150 tentativas por origem a cada minuto, 24 por conta a cada cinco minutos e oito por combinação de conta e origem a cada cinco minutos. A reautorização de recebimentos e expedições usa uma janela independente de cinco minutos com 30 tentativas por operador autenticado, 24 por conta de supervisor e oito por combinação. Tentativas válidas e inválidas contam, pois a reserva ocorre antes da verificação da senha. Os limites podem ser ajustados com `WMS_AUTH_LIMITE_ORIGEM`, `WMS_AUTH_LIMITE_CONTA`, `WMS_AUTH_LIMITE_CONTA_ORIGEM` e `WMS_AUTH_LIMITE_OPERADOR`.

Um bloqueio responde com HTTP 429 e `Retry-After` em segundos. O primeiro bloqueio de cada contador é registrado como `AUTENTICACAO_LIMITADA` para o monitoramento. O limite por origem usa o endereço remoto reconhecido pelo Quarkus. Atrás de proxy, valide quais endereços chegam à aplicação antes de ajustar limites. Encaminhe endereços de clientes apenas por proxies de confiança que descartem os cabeçalhos enviados diretamente pelo cliente. Monitore os bloqueios e confirme o limite no proxy do ambiente publicado.

`POST /api/{slug}/pedidos` e `POST /api/{slug}/recebimentos` aceitam o cabeçalho opcional `Idempotency-Key` com um UUID. A mesma chave e os mesmos dados retornam a resposta da primeira criação, incluindo `Location`. A mesma chave com dados diferentes retorna HTTP 409. O painel conserva a chave para reenvios enquanto o formulário de criação estiver aberto. Um novo formulário recebe outra chave, mesmo que seus dados sejam iguais.

O painel consulta `GET /api/{slug}/produtos/paginados`, `GET /api/{slug}/pedidos/paginados` e `GET /api/{slug}/pedidos/reservas/paginadas`. As rotas retornam `registros` e `temMais`, da ordem mais recente para a mais antiga. A página começa em zero. O limite padrão é 50 e aceita valores de 1 a 100. Os filtros e a busca são aplicados antes da paginação. As rotas anteriores continuam aceitando os consumidores existentes.

### Central de Alertas

Aplique `db/022-central-de-alertas.sql` após a migração 021. Para ambientes com usuário de execução separado, conceda `SELECT`, `INSERT` e `UPDATE` em `alerta_operacional` e `alerta_operacional_atualizacao`, `SELECT` e `INSERT` em `alerta_operacional_leitura` e `USAGE` na sequência de `alerta_operacional`.

A central registra pendências detectadas a partir da primeira consulta e acompanha a regularização com atualização periódica. A leitura é individual. Os alertas de prazo usam a mesma regra do Dashboard, e os de estoque seguem a estratégia de estoque da unidade. O histórico começa com a ativação da nova central.

### Indicadores do dashboard

Aplique `db/021-indicadores-dashboard.sql` após a migração 020 e antes de iniciar esta versão do backend. Os novos indicadores usam o mesmo isolamento por unidade das tabelas operacionais existentes.

Em **Configurações › Estratégias › Pedidos**, o prazo de expedição é contado em dias corridos após a criação do pedido, com padrão de dois dias. O pedido ainda aberto entra em atraso no dia seguinte ao vencimento. Em **Configurações › Usuários**, marque as funções de separador e conferente para incluir o operador nos respectivos rankings. A produtividade atribui cada documento ao usuário que concluiu a etapa. Totais podem incluir operações sem usuário identificado. A migração preserva os registros anteriores e as métricas de expedição e recebimento começam quando o WMS passa a registrar as conclusões.

### Integrações com ERP e intermediadores

Aplique `db/019-integracoes.sql`. A conta de execução precisa de `SELECT`, `INSERT` e `UPDATE` em `integracao_chave`, `integracao_destino` e `integracao_entrega`, de `SELECT` e `INSERT` em `integracao_log` e de `USAGE` nas novas sequências. Em produção, configure `WMS_INTEGRACAO_KEY` com pelo menos 32 caracteres e mantenha a mesma chave entre instâncias e reinícios. Em ambiente local, a aplicação pode usar `WMS_JWT_SECRET` como origem para a chave de criptografia. `WMS_INTEGRACAO_ENVIOS=false` pausa o despacho da fila.

Em **Configurações › Integrações**, o supervisor titular cadastra destinos de saída e gera credenciais de entrada da própria unidade. Um operador pode consultar os registros quando tiver a permissão **Logs de integração**.

#### API de entrada

O contrato OpenAPI está em `/api/{slug}/integracoes/v1/swagger.json` e no link **Swagger JSON** em **Configurações de integração**. Inclui as rotas de entrada e o formato dos eventos de saída.

Use o prefixo `/api/{slug}/integracoes/v1` e envie `Authorization: Bearer <token>`. Gere uma UUID por operação e envie em `Idempotency-Key` nas requisições `POST`. Em caso de dúvida sobre a resposta, repita com a mesma chave, rota e corpo. Uma chave já usada com outro corpo ou rota retorna `409`. Alguns `POST` de confirmação aceitam um corpo vazio.

| Método e rota após o prefixo | Operação | Escopo |
| --- | --- | --- |
| `POST /pedidos` | Cria pedido seguindo a estratégia de estoque da unidade | `PEDIDOS` |
| `GET /pedidos/{id}` | Consulta pedido e confirmação recebida da integração | `PEDIDOS` |
| `POST /pedidos/{id}/confirmar` | Registra o aceite do pedido existente | `PEDIDOS` |
| `POST /recebimentos` | Cria recebimento em rascunho | `RECEBIMENTOS` |
| `GET /recebimentos/{id}` | Consulta itens e status da entrada | `RECEBIMENTOS` |
| `POST /recebimentos/{id}/confirmar` | Confirma a entrada conforme as regras do coletor | `RECEBIMENTOS` |
| `GET /estoque` | Consulta saldos por `codigoProduto` ou por `pagina` | `ESTOQUE_LEITURA` |
| `GET /movimentacoes` | Consulta o histórico com filtros de produto, tipo, período, transação e documento | `ESTOQUE_LEITURA` |
| `GET /inventarios` | Lista contagens por `pagina` | `ESTOQUE_LEITURA` |
| `POST /inventarios` | Registra uma contagem pendente | `ESTOQUE_AJUSTE` |
| `POST /inventarios/{id}/aprovar` | Aprova uma contagem, respeitando as reservas | `ESTOQUE_AJUSTE` |
| `POST /ajustes-estoque` | Registra e aprova a contagem em uma transação | `ESTOQUE_AJUSTE` |
| `POST /expedicoes` | Cria uma expedição pendente para um `pedidoId` | `EXPEDICAO` |
| `GET /pedidos/{id}/expedicao` | Localiza a expedição a partir do ID do pedido | `EXPEDICAO` |
| `GET /expedicoes/{id}` | Consulta status e faturamento | `EXPEDICAO` |
| `POST /expedicoes/{id}/faturamento` | Vincula uma NF-e de saída à expedição pendente do armazém | `FATURAMENTO` |
| `POST /expedicoes/{id}/confirmar` | Expede respeitando separação, checkout e leituras da unidade | `EXPEDICAO` |

Em pedidos e recebimentos, os itens aceitam `codigoProduto` ou `produtoId` e a `quantidade` na unidade base. Pedidos levam `tipo` (`FISICO` ou `VIRTUAL`) e podem incluir `numeroExterno`, `plataforma`, `cliente` e `canalOperacional` (`BALCAO` ou `ENTREGA`). Recebimentos podem incluir `fornecedor`, `data`, `notaFiscal` e `custoUnitario` por item. Para produtos controlados, informe também `codigoLote` e `validade` no formato `AAAA-MM-DD`. Contagens usam `codigoProduto` ou `produtoId`, `quantidade` total contada e `motivo`.

O faturamento recebe `numero`, `serie` e `chaveAcesso` de 44 dígitos. O ERP ou sistema fiscal faz a emissão e autorização da NF-e. O PonteWMS registra a nota vinculada à expedição.

#### Envios e logs

Selecione os eventos, o método (`POST`, `PUT` ou `PATCH`), o `Content-Type` e a autenticação (`Basic`, `Bearer` ou nenhuma). O destino precisa ter domínio público e HTTPS na porta 443. Use JSON, tipos `application/*+json` ou `application/x-www-form-urlencoded`. Em formulário, o JSON vai no campo `payload`.

O envelope JSON contém `id`, `evento`, `ocorridoEm` e `dados`. O destino pode deduplicar usando `id` ou o cabeçalho `Idempotency-Key`. A fila tenta novamente após falhas de rede, HTTP 408, 429 e 5xx, com até quatro tentativas no total. Cada tentativa feita é registrada. Alterar ou desativar um destino invalida as entregas pendentes da configuração anterior.

A tela de logs mostra método, evento, direção, sistema, horário, resposta HTTP e duração, com detalhes do payload e da resposta. Credenciais reconhecidas são ocultadas e conteúdos grandes são limitados.

Aplique a migração `db/020-exclusao-destinos-integracao.sql` depois da migração 019. A exclusão libera o nome para um novo cadastro, descarta a credencial armazenada e cancela os envios pendentes. Tentativas registradas continuam disponíveis nos logs.

### Empacotamento

The application can be packaged using:

```shell script
./mvnw package
```

It produces the `quarkus-run.jar` file in the `target/quarkus-app/` directory.
Be aware that it’s not an _über-jar_ as the dependencies are copied into the `target/quarkus-app/lib/` directory.

The application is now runnable using `java -jar target/quarkus-app/quarkus-run.jar`.

If you want to build an _über-jar_, execute the following command:

```shell script
./mvnw package -Dquarkus.package.jar.type=uber-jar
```

The application, packaged as an _über-jar_, is now runnable using `java -jar target/*-runner.jar`.

## Creating a native executable

You can create a native executable using:

```shell script
./mvnw package -Dnative
```

Or, if you don't have GraalVM installed, you can run the native executable build in a container using:

```shell script
./mvnw package -Dnative -Dquarkus.native.container-build=true
```

You can then execute your native executable with: `./target/mini-system-wms-1.0.0-SNAPSHOT-runner`

If you want to learn more about building native executables, please consult <https://quarkus.io/guides/maven-tooling>.

## Related Guides

- REST ([guide](https://quarkus.io/guides/rest)): A Jakarta REST implementation utilizing build time processing and Vert.x. This extension is not compatible with the quarkus-resteasy extension, or any of the extensions that depend on it.
- REST Jackson ([guide](https://quarkus.io/guides/rest#json-serialisation)): Jackson serialization support for Quarkus REST. This extension is not compatible with the quarkus-resteasy extension, or any of the extensions that depend on it
- Hibernate ORM with Panache ([guide](https://quarkus.io/guides/hibernate-orm-panache)): Simplify your persistence code for Hibernate ORM via the active record or the repository pattern
- JDBC Driver - PostgreSQL ([guide](https://quarkus.io/guides/datasource)): Connect to the PostgreSQL database via JDBC

## Provided Code

### Hibernate ORM

Create your first JPA entity

[Related guide section...](https://quarkus.io/guides/hibernate-orm)


[Related Hibernate with Panache section...](https://quarkus.io/guides/hibernate-orm-panache)


### REST

Easily start your REST Web Services

[Related guide section...](https://quarkus.io/guides/getting-started-reactive#reactive-jax-rs-resources)
