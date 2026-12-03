package mini.system.wms.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.cadastroProduto.CadastroProdutoRequest;
import mini.system.wms.api.dto.cadastroProduto.CadastroProdutoRequest.EmbalagemRequest;
import mini.system.wms.api.dto.cadastroProduto.ComposicaoPalete;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.ProdutoEmbalagem;
import mini.system.wms.entity.UnidadeMedida;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ProdutoRepository;
import mini.system.wms.repository.ProdutoEmbalagemRepository;
import mini.system.wms.repository.UnidadeMedidaRepository;

/**
 * CRUD de produtos. Código duplicado -> {@link ConflictException} (409);
 * {@code unidadeMedidaId} inexistente -> {@link EntityNotFoundException} (404,
 * AC-2). Quando {@code estoqueMinimo} vem nulo aplica o
 * {@code estoqueMinimoPadrao} da estratégia de estoque (NIT-2). Saldos nunca são
 * definidos via CRUD (AC-3); novo produto nasce com saldos zerados. Exclusão é
 * lógica.
 */
@ApplicationScoped
public class ProdutoService {

    private final ProdutoRepository repository;
    private final UnidadeMedidaRepository unidadeRepository;
    private final EstrategiaService estrategiaService;
    private final ProdutoEmbalagemRepository embalagemRepository;

    public ProdutoService(ProdutoRepository repository,
                          UnidadeMedidaRepository unidadeRepository,
                          EstrategiaService estrategiaService,
                          ProdutoEmbalagemRepository embalagemRepository) {
        this.repository = repository;
        this.unidadeRepository = unidadeRepository;
        this.estrategiaService = estrategiaService;
        this.embalagemRepository = embalagemRepository;
    }

    /**
     * Lista produtos; quando {@code ativo} é informado, filtra por esse estado.
     */
    public List<Produto> listar(Boolean ativo) {
        if (ativo == null) {
            return repository.listAll();
        }
        return repository.list("ativo", ativo);
    }

    public mini.system.wms.api.dto.PaginaConsulta<Produto> listarPagina(Boolean ativo, String busca, int pagina, int limite) {
        String criterio = "from Produto p where 1 = 1";
        var filtros = new java.util.ArrayList<>();
        if (ativo != null) {
            criterio += " and p.ativo = ?1";
            filtros.add(ativo);
        }
        var termo = mini.system.wms.api.dto.PaginaConsulta.padraoBusca(busca);
        if (termo != null) {
            int indice = filtros.size() + 1;
            criterio += """
                     and (cast(function('pontewms_busca', p.codigo) as String) like ?%1$d escape '!'
                       or cast(function('pontewms_busca', p.nome) as String) like ?%1$d escape '!'
                       or exists (select 1 from ProdutoEmbalagem e where e.produto = p and e.ean13 like ?%1$d escape '!'))
                    """.formatted(indice);
            filtros.add(termo);
        }
        return mini.system.wms.api.dto.PaginaConsulta.consultar(
                repository.find(criterio + " order by p.id desc", filtros.toArray()), pagina, limite);
    }

    public Produto get(Long id) {
        Produto entity = repository.findById(id);
        if (entity == null) {
            throw new EntityNotFoundException("Produto não encontrado: " + id);
        }
        return entity;
    }

    @Transactional
    public Produto criar(CadastroProdutoRequest request) {
        repository.findByCodigo(request.codigo()).ifPresent(p -> {
            throw new ConflictException("Já existe um produto com o código " + request.codigo());
        });
        UnidadeMedida unidade = resolverUnidade(request.unidadeMedidaId());

        Produto entity = new Produto();
        entity.codigo = request.codigo();
        entity.nome = request.nome();
        entity.descricao = request.descricao();
        entity.unidadeMedida = unidade;
        entity.estoqueMinimo = resolverEstoqueMinimo(request.estoqueMinimo());
        entity.precoVenda = resolverValor(request.precoVenda(), BigDecimal.ZERO);
        entity.saldoFisico = 0;
        entity.saldoReservado = 0;
        entity.ativo = true;
        entity.controlaLote = Boolean.TRUE.equals(request.controlaLote());
        salvarEmbalagens(entity, request, null, null);
        repository.persist(entity);
        return entity;
    }

    @Transactional
    public Produto atualizar(Long id, CadastroProdutoRequest request) {
        Produto entity = repository.findByIdForUpdate(id);
        if (entity == null) throw new EntityNotFoundException("Produto não encontrado: " + id);
        Long baseAnterior = entity.unidadeMedida.id;
        String eanAnterior = entity.ean13Base();
        if (!entity.codigo.equals(request.codigo())) {
            repository.findByCodigo(request.codigo()).ifPresent(p -> {
                throw new ConflictException("Já existe um produto com o código " + request.codigo());
            });
        }
        UnidadeMedida unidade = resolverUnidade(request.unidadeMedidaId());

        if (!baseAnterior.equals(unidade.id) && (entity.saldoFisico != 0 || entity.saldoReservado != 0
                || !repository.getEntityManager().createQuery("""
                        select p.id from Produto p where p.id = :id and (
                            exists (select m.id from MovimentacaoEstoque m where m.produto = p)
                            or exists (select i.id from PedidoItem i where i.produto = p)
                            or exists (select i.id from RecebimentoItem i where i.produto = p))
                        """, Long.class).setParameter("id", id).getResultList().isEmpty())) {
            throw new ConflictException("A unidade base não pode mudar depois que o produto é utilizado.");
        }
        entity.codigo = request.codigo();
        entity.nome = request.nome();
        entity.descricao = request.descricao();
        entity.unidadeMedida = unidade;
        entity.estoqueMinimo = resolverEstoqueMinimo(request.estoqueMinimo());
        entity.precoVenda = resolverValor(request.precoVenda(), entity.precoVenda);
        if (request.controlaLote() != null && request.controlaLote() != entity.controlaLote) {
            if (entity.saldoFisico != 0 || entity.saldoReservado != 0
                    || (!request.controlaLote() && !repository.getEntityManager().createNativeQuery(
                        "select id from lote_estoque where produto_id = :produto")
                        .setParameter("produto", id).setMaxResults(1).getResultList().isEmpty())) {
                throw new ConflictException("Altere o controle de lote com o saldo zerado e antes de registrar lotes.");
            }
            entity.controlaLote = request.controlaLote();
        }
        salvarEmbalagens(entity, request, baseAnterior, eanAnterior);
        // Saldos nunca são alterados via CRUD (AC-3).
        return entity;
    }

    /**
     * Exclusão lógica: marca {@code ativo = false}.
     */
    @Transactional
    public void deletar(Long id) {
        Produto entity = get(id);
        entity.ativo = false;
    }

    /**
     * Reativa um produto previamente inativado: marca {@code ativo = true}.
     */
    @Transactional
    public Produto reativar(Long id) {
        Produto entity = get(id);
        entity.ativo = true;
        return entity;
    }

    private void salvarEmbalagens(Produto produto, CadastroProdutoRequest request,
            Long baseAnterior, String eanAnterior) {
        Map<Long, EmbalagemRequest> desejadas = new LinkedHashMap<>();
        Long base = produto.unidadeMedida.id;
        String eanBase = request.ean13() == null ? eanAnterior : request.ean13().strip();
        if (eanBase != null && !eanBase.isEmpty()) {
            desejadas.put(base, new EmbalagemRequest(base, eanBase, 1, null, false));
        }

        Map<Long, EmbalagemRequest> atuais = new LinkedHashMap<>();
        for (ProdutoEmbalagem embalagem : produto.embalagens) {
            Long unidade = embalagem.unidadeMedida.id;
            var atual = new EmbalagemRequest(unidade, embalagem.ean13, embalagem.fatorConversao,
                    ComposicaoPalete.from(embalagem), embalagem.codigoInterno);
            atuais.put(unidade, atual);
            if (request.embalagens() == null && !unidade.equals(baseAnterior) && !unidade.equals(base)) {
                desejadas.put(unidade, atual);
            }
        }
        if (request.embalagens() != null) {
            for (var embalagem : request.embalagens()) {
                Long unidade = embalagem.unidadeMedidaId();
                if (unidade.equals(base) || desejadas.containsKey(unidade)) {
                    throw new BusinessException("Cadastre apenas um código de barras por unidade de medida do produto.");
                }
                var atual = atuais.get(unidade);
                Integer fator = embalagem.fatorConversao() != null ? embalagem.fatorConversao()
                        : atual == null ? null : atual.fatorConversao();
                if (fator == null || fator <= 0) {
                    throw new BusinessException("Informe quantas unidades-base compõem cada embalagem.");
                }
                ComposicaoPalete palete = embalagem.palete();
                if (palete != null && palete.alturaCm() != null) {
                    palete = new ComposicaoPalete(palete.unidadeComponenteId(), palete.lastro(), palete.camadas(),
                            palete.alturaCm().stripTrailingZeros());
                } else if (palete == null && embalagem.fatorConversao() == null && atual != null) {
                    palete = atual.palete();
                }
                String codigo = embalagem.ean13().strip();
                boolean interno = embalagem.codigoInterno() != null ? embalagem.codigoInterno()
                        : atual != null && codigo.equals(atual.ean13()) && atual.codigoInterno();
                desejadas.put(unidade, new EmbalagemRequest(unidade, codigo, fator, palete, interno));
            }
        }
        boolean mesmasEmbalagens = desejadas.equals(atuais);
        if (mesmasEmbalagens && base.equals(baseAnterior)) return;

        var codigos = new HashSet<String>();
        var novas = desejadas.values().stream().map(config -> {
            String ean = config.ean13();
            validarCodigoBarras(ean, config.codigoInterno(), produto.id);
            if (!codigos.add(ean)) throw new ConflictException("Cada embalagem precisa de um código de barras diferente.");
            ProdutoEmbalagem embalagem = new ProdutoEmbalagem();
            embalagem.produto = produto;
            embalagem.unidadeMedida = resolverUnidade(config.unidadeMedidaId());
            embalagem.ean13 = ean;
            embalagem.codigoInterno = config.codigoInterno();
            embalagem.fatorConversao = config.fatorConversao();
            ComposicaoPalete palete = config.palete();
            if (palete != null) {
                var componente = desejadas.get(palete.unidadeComponenteId());
                if (!base.equals(palete.unidadeComponenteId()) && (componente == null || componente.palete() != null)) {
                    throw new BusinessException("Selecione uma unidade ou caixa do produto para compor o palete.");
                }
                embalagem.unidadeComponenteId = palete.unidadeComponenteId();
                embalagem.lastro = palete.lastro();
                embalagem.camadas = palete.camadas();
                embalagem.alturaCm = palete.alturaCm();
            }
            return embalagem;
        }).toList();

        if (mesmasEmbalagens) return;
        if (!produto.embalagens.isEmpty()) {
            produto.embalagens.clear();
            embalagemRepository.flush();
        }
        produto.embalagens.addAll(novas);
    }

    private void validarCodigoBarras(String codigo, boolean interno, Long produtoId) {
        if (!codigo.matches("[0-9]{1,32}")) {
            throw new BusinessException("Informe um código de barras com até 32 dígitos, somente números.");
        }
        if (!interno) validarGtin(codigo);
        embalagemRepository.find("ean13", codigo).firstResultOptional()
                .filter(embalagem -> !embalagem.produto.id.equals(produtoId))
                .ifPresent(embalagem -> {
                    throw new ConflictException("Este código de barras já está cadastrado nesta unidade.");
                });
    }

    private void validarGtin(String codigo) {
        int tamanho = codigo.length();
        if (tamanho != 8 && tamanho != 12 && tamanho != 13 && tamanho != 14) {
            throw new BusinessException("O GTIN " + codigo + " deve ter 8, 12, 13 ou 14 dígitos.");
        }
        int peso = 3;
        int soma = 0;
        for (int i = tamanho - 2; i >= 0; i--) {
            soma += (codigo.charAt(i) - '0') * peso;
            peso = 4 - peso;
        }
        int esperado = (10 - soma % 10) % 10;
        if (esperado != codigo.charAt(tamanho - 1) - '0') {
            throw new BusinessException("Dígito verificador do GTIN " + codigo + " incorreto. "
                    + "Para os dígitos informados, o verificador esperado é " + esperado + ". Confira a etiqueta.");
        }
    }

    private UnidadeMedida resolverUnidade(Long unidadeMedidaId) {
        UnidadeMedida unidade = unidadeRepository.findById(unidadeMedidaId);
        if (unidade == null) {
            throw new EntityNotFoundException("Unidade de medida não encontrada: " + unidadeMedidaId);
        }
        return unidade;
    }

    /**
     * Valor unitário informado (2 casas decimais) ou, se ausente, o atual.
     */
    private BigDecimal resolverValor(BigDecimal informado, BigDecimal atual) {
        BigDecimal valor = informado != null ? informado : (atual != null ? atual : BigDecimal.ZERO);
        return valor.setScale(2, RoundingMode.HALF_UP);
    }

    private int resolverEstoqueMinimo(Integer estoqueMinimo) {
        if (estoqueMinimo != null) {
            return estoqueMinimo;
        }
        return estrategiaService.getEstoque().estoqueMinimoPadrao;
    }
}
