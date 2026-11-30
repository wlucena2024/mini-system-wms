package mini.system.wms.service;

import java.util.function.Supplier;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.estrategia.EstrategiaEstoqueDto;
import mini.system.wms.api.dto.estrategia.EstrategiaExpedicaoDto;
import mini.system.wms.api.dto.estrategia.EstrategiaPedidoDto;
import mini.system.wms.api.dto.estrategia.EstrategiaRecebimentoDto;
import mini.system.wms.entity.EstrategiaEstoque;
import mini.system.wms.entity.EstrategiaExpedicao;
import mini.system.wms.entity.EstrategiaPedido;
import mini.system.wms.entity.EstrategiaRecebimento;
import mini.system.wms.entity.enums.AreaEstrategia;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.EstrategiaEstoqueRepository;
import mini.system.wms.repository.EstrategiaExpedicaoRepository;
import mini.system.wms.repository.EstrategiaPedidoRepository;
import mini.system.wms.repository.EstrategiaRecebimentoRepository;
import mini.system.wms.security.ArmazemAutenticado;

/**
 * Serviço do painel de estratégias. Cada área é um singleton (id fixo = 1),
 * inicializado preguiçosamente com os defaults de projeto na primeira leitura.
 * Expõe getters tipados usados pelos demais serviços.
 */
@ApplicationScoped
public class EstrategiaService {

    private static final Long SINGLETON_ID = 1L;

    private final EstrategiaEstoqueRepository estoqueRepository;
    private final EstrategiaPedidoRepository pedidoRepository;
    private final EstrategiaRecebimentoRepository recebimentoRepository;
    private final EstrategiaExpedicaoRepository expedicaoRepository;
    @Inject
    EntityManager entityManager;
    @Inject
    ArmazemAutenticado armazemAutenticado;

    public EstrategiaService(EstrategiaEstoqueRepository estoqueRepository,
            EstrategiaPedidoRepository pedidoRepository,
            EstrategiaRecebimentoRepository recebimentoRepository,
            EstrategiaExpedicaoRepository expedicaoRepository) {
        this.estoqueRepository = estoqueRepository;
        this.pedidoRepository = pedidoRepository;
        this.recebimentoRepository = recebimentoRepository;
        this.expedicaoRepository = expedicaoRepository;
    }

    // --- Typed getters (entities), used by other services ---

    /**
     * Retorna a estratégia de estoque, criando o singleton com defaults se preciso.
     */
    @Transactional
    public EstrategiaEstoque getEstoque() {
        EstrategiaEstoque entity = procurarParaInicializar(() -> estoqueRepository.findById(SINGLETON_ID));
        if (entity == null) {
            entity = new EstrategiaEstoque();
            entity.id = SINGLETON_ID;
            estoqueRepository.persist(entity);
        }
        return entity;
    }

    /**
     * Retorna a estratégia de pedido, criando o singleton com defaults se preciso.
     */
    @Transactional
    public EstrategiaPedido getPedido() {
        EstrategiaPedido entity = procurarParaInicializar(() -> pedidoRepository.findById(SINGLETON_ID));
        if (entity == null) {
            entity = new EstrategiaPedido();
            entity.id = SINGLETON_ID;
            pedidoRepository.persist(entity);
        }
        return entity;
    }

    /**
     * Retorna a estratégia de recebimento, criando o singleton com defaults se preciso.
     */
    @Transactional
    public EstrategiaRecebimento getRecebimento() {
        EstrategiaRecebimento entity = procurarParaInicializar(() -> recebimentoRepository.findById(SINGLETON_ID));
        if (entity == null) {
            entity = new EstrategiaRecebimento();
            entity.id = SINGLETON_ID;
            recebimentoRepository.persist(entity);
        }
        return entity;
    }

    /**
     * Retorna a estratégia de expedição, criando o singleton com defaults se preciso.
     */
    @Transactional
    public EstrategiaExpedicao getExpedicao() {
        EstrategiaExpedicao entity = procurarParaInicializar(() -> expedicaoRepository.findById(SINGLETON_ID));
        if (entity == null) {
            entity = new EstrategiaExpedicao();
            entity.id = SINGLETON_ID;
            expedicaoRepository.persist(entity);
        }
        return entity;
    }

    private <T> T procurarParaInicializar(Supplier<T> buscar) {
        T existente = buscar.get();
        if (existente != null) {
            return existente;
        }
        // O dashboard pode consultar várias estratégias em paralelo na primeira visita.
        entityManager.createNativeQuery("""
                select 1 from pg_advisory_xact_lock(hashtextextended(
                    'pontewms:estrategia:' || coalesce(nullif(current_setting('pontewms.armazem_id', true), ''), 'teste'), 0))
                """).getSingleResult();
        return buscar.get();
    }

    // --- DTO-facing get/update by area (used by EstrategiaResource) ---

    /**
     * Lê a estratégia da área informada como DTO.
     */
    @Transactional
    public Object get(AreaEstrategia area) {
        return switch (area) {
            case ESTOQUE -> EstrategiaEstoqueDto.from(getEstoque());
            case PEDIDO -> EstrategiaPedidoDto.from(getPedido());
            case RECEBIMENTO -> EstrategiaRecebimentoDto.from(getRecebimento(), armazemAutenticado.ehArmazem());
            case EXPEDICAO -> EstrategiaExpedicaoDto.from(getExpedicao(), armazemAutenticado.ehArmazem());
        };
    }

    /**
     * Atualiza a estratégia da área ESTOQUE.
     */
    @Transactional
    public EstrategiaEstoqueDto updateEstoque(EstrategiaEstoqueDto dto) {
        EstrategiaEstoque entity = getEstoque();
        entity.estoqueMinimoPadrao = dto.estoqueMinimoPadrao();
        entity.alertaBaixoEstoqueAtivo = dto.alertaBaixoEstoqueAtivo();
        return EstrategiaEstoqueDto.from(entity);
    }

    /**
     * Atualiza a estratégia da área PEDIDO.
     */
    @Transactional
    public EstrategiaPedidoDto updatePedido(EstrategiaPedidoDto dto) {
        EstrategiaPedido entity = getPedido();
        entity.modoBaixa = dto.modoBaixa();
        entity.prefixoFisico = dto.prefixoFisico();
        entity.prefixoVirtual = dto.prefixoVirtual();
        entity.numeroInicialFisico = dto.numeroInicialFisico();
        entity.numeroInicialVirtual = dto.numeroInicialVirtual();
        entity.incremento = dto.incremento();
        entity.numeracaoAutomaticaAtiva = dto.numeracaoAutomaticaAtiva();
        if(dto.diasSemanaDashboard() != null){
            entity.diasSemanaDashboard = dto.diasSemanaDashboard();
        }
        return EstrategiaPedidoDto.from(entity);
    }

    /**
     * Atualiza a estratégia da área RECEBIMENTO.
     */
    @Transactional
    public EstrategiaRecebimentoDto updateRecebimento(EstrategiaRecebimentoDto dto) {
        EstrategiaRecebimento entity = getRecebimento();
        entity.autoConfirmar = dto.autoConfirmar();
        boolean ehArmazem = armazemAutenticado.ehArmazem();
        if (!ehArmazem && dto.coletorAtivo() != null) {
            entity.coletorAtivo = dto.coletorAtivo();
        }
        return EstrategiaRecebimentoDto.from(entity, ehArmazem);
    }

    public boolean coletorRecebimentoAtivo() {
        return armazemAutenticado.ehArmazem() || getRecebimento().coletorAtivo;
    }

    /**
     * Atualiza a estratégia da área EXPEDICAO.
     */
    @Transactional
    public EstrategiaExpedicaoDto updateExpedicao(EstrategiaExpedicaoDto dto) {
        EstrategiaExpedicao entity = getExpedicao();
        entity.observacoes = dto.observacoes();
        boolean ehArmazem = armazemAutenticado.ehArmazem();
        if (!ehArmazem && dto.coletoresAtivos() != null) {
            entity.coletoresAtivos = dto.coletoresAtivos();
        }
        if (!ehArmazem && dto.checkoutAtivo() != null) {
            entity.checkoutAtivo = dto.checkoutAtivo();
        }
        return EstrategiaExpedicaoDto.from(entity, ehArmazem);
    }

    public boolean coletoresSaidaAtivos() {
        if (armazemAutenticado.ehArmazem()) return true;
        var estrategia = getExpedicao();
        return estrategia.coletoresAtivos || estrategia.checkoutAtivo;
    }

    public boolean checkoutAtivo() {
        return armazemAutenticado.ehArmazem() || getExpedicao().checkoutAtivo;
    }

    /**
     * Mapeia o segmento de path para a área; desconhecida -> 404.
     */
    public AreaEstrategia parseArea(String area) {
        if (area == null) {
            throw new EntityNotFoundException("Área de estratégia não encontrada: " + area);
        }
        try {
            return AreaEstrategia.valueOf(area.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new EntityNotFoundException("Área de estratégia não encontrada: " + area);
        }
    }
}
