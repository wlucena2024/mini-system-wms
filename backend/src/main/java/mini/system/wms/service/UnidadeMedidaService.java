package mini.system.wms.service;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.cadastroUnidade.CadastroUnidadeRequest;
import mini.system.wms.entity.UnidadeMedida;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.UnidadeMedidaRepository;

/**
 * CRUD de unidades de medida. Sigla duplicada -> {@link ConflictException}
 * (409, AC-1). Exclusão é lógica ({@code ativo = false}).
 */
@ApplicationScoped
public class UnidadeMedidaService {

    private final UnidadeMedidaRepository repository;

    public UnidadeMedidaService(UnidadeMedidaRepository repository) {
        this.repository = repository;
    }

    public List<UnidadeMedida> listar() {
        return repository.listAll();
    }

    public UnidadeMedida get(Long id) {
        UnidadeMedida entity = repository.findById(id);
        if (entity == null) {
            throw new EntityNotFoundException("Unidade de medida não encontrada: " + id);
        }
        return entity;
    }

    @Transactional
    public UnidadeMedida criar(CadastroUnidadeRequest request) {
        repository.findBySigla(request.sigla()).ifPresent(u -> {
            throw new ConflictException("Já existe uma unidade de medida com a sigla " + request.sigla());
        });
        UnidadeMedida entity = new UnidadeMedida();
        entity.sigla = request.sigla();
        entity.descricao = request.descricao();
        entity.ativo = request.ativo() == null ? true : request.ativo();
        repository.persist(entity);
        return entity;
    }

    @Transactional
    public UnidadeMedida atualizar(Long id, CadastroUnidadeRequest request) {
        UnidadeMedida entity = get(id);
        if (!entity.sigla.equals(request.sigla())) {
            repository.findBySigla(request.sigla()).ifPresent(u -> {
                throw new ConflictException("Já existe uma unidade de medida com a sigla " + request.sigla());
            });
        }
        entity.sigla = request.sigla();
        entity.descricao = request.descricao();
        if (request.ativo() != null) {
            entity.ativo = request.ativo();
        }
        return entity;
    }

    /**
     * Exclusão lógica: marca {@code ativo = false}.
     */
    @Transactional
    public void deletar(Long id) {
        UnidadeMedida entity = get(id);
        entity.ativo = false;
    }
}
