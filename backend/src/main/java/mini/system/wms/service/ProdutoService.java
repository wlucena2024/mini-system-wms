package mini.system.wms.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.cadastroProduto.CadastroProdutoRequest;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.UnidadeMedida;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ProdutoRepository;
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

    public ProdutoService(ProdutoRepository repository,
                          UnidadeMedidaRepository unidadeRepository,
                          EstrategiaService estrategiaService) {
        this.repository = repository;
        this.unidadeRepository = unidadeRepository;
        this.estrategiaService = estrategiaService;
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
        entity.ean13 = validarEan13(request.ean13(), null);
        entity.nome = request.nome();
        entity.descricao = request.descricao();
        entity.unidadeMedida = unidade;
        entity.estoqueMinimo = resolverEstoqueMinimo(request.estoqueMinimo());
        entity.valorUnitario = resolverValor(request.valorUnitario(), BigDecimal.ZERO);
        entity.saldoFisico = 0;
        entity.saldoReservado = 0;
        entity.ativo = true;
        repository.persist(entity);
        return entity;
    }

    @Transactional
    public Produto atualizar(Long id, CadastroProdutoRequest request) {
        Produto entity = get(id);
        if (!entity.codigo.equals(request.codigo())) {
            repository.findByCodigo(request.codigo()).ifPresent(p -> {
                throw new ConflictException("Já existe um produto com o código " + request.codigo());
            });
        }
        UnidadeMedida unidade = resolverUnidade(request.unidadeMedidaId());

        entity.codigo = request.codigo();
        if (request.ean13() != null) {
            entity.ean13 = validarEan13(request.ean13(), entity.id);
        }
        entity.nome = request.nome();
        entity.descricao = request.descricao();
        entity.unidadeMedida = unidade;
        entity.estoqueMinimo = resolverEstoqueMinimo(request.estoqueMinimo());
        entity.valorUnitario = resolverValor(request.valorUnitario(), entity.valorUnitario);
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

    private String validarEan13(String valor, Long produtoId) {
        if (valor == null || valor.isBlank()) return null;
        String ean13 = valor.strip();
        if (!ean13.matches("[0-9]{13}")) {
            throw new BusinessException("O EAN-13 deve ter 13 dígitos.");
        }
        int soma = 0;
        for (int i = 0; i < 12; i++) {
            soma += (ean13.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        }
        if ((10 - soma % 10) % 10 != ean13.charAt(12) - '0') {
            throw new BusinessException("O dígito verificador do EAN-13 está incorreto.");
        }
        repository.find("ean13", ean13).firstResultOptional()
                .filter(produto -> !produto.id.equals(produtoId))
                .ifPresent(produto -> {
                    throw new ConflictException("Este EAN-13 já está cadastrado nesta unidade.");
                });
        return ean13;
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
