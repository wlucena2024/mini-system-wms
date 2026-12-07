package mini.system.wms.resource;

import java.util.List;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.entity.Armazem;
import mini.system.wms.util.HorarioOperacional;
import mini.system.wms.security.AdministradorAutenticado;

@Transactional
@Path("/api/admin/transferencias/vinculos")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class VinculoTransferenciaResource {
    public record Alteracao(@NotNull Long origemId, @NotNull Long destinoId, boolean ativo) {}
    public record Vinculo(long origemId, String origem, long destinoId, String destino, boolean ativo) {}
    private final EntityManager em;
    private final AdministradorAutenticado administrador;

    public VinculoTransferenciaResource(EntityManager em, AdministradorAutenticado administrador) {
        this.em = em;
        this.administrador = administrador;
    }

    @GET
    @SuppressWarnings("unchecked")
    public List<Vinculo> listar() {
        administrador.exigir();
        List<Object[]> rows = em.createNativeQuery("""
                select v.origem_id, o.nome, v.destino_id, d.nome, v.ativo
                from vinculo_transferencia v join armazem o on o.id = v.origem_id
                join armazem d on d.id = v.destino_id order by o.nome, d.nome
                """).getResultList();
        return rows.stream().map(r -> new Vinculo(((Number) r[0]).longValue(), (String) r[1],
                ((Number) r[2]).longValue(), (String) r[3], (boolean) r[4])).toList();
    }

    @PUT
    public void salvar(@Valid @NotNull Alteracao alteracao) {
        administrador.exigir();
        if (alteracao.origemId().equals(alteracao.destinoId())) throw new ConflictException("As unidades devem ser diferentes.");
        var origem = em.find(Armazem.class, alteracao.origemId());
        var destino = em.find(Armazem.class, alteracao.destinoId());
        if (origem == null || destino == null) throw new ConflictException("Uma das unidades não existe.");
        if (origem.demonstracao || destino.demonstracao) {
            throw new ConflictException("Unidades de demonstração são isoladas de transferências entre unidades.");
        }
        int resultado = em.createNativeQuery("""
                insert into vinculo_transferencia (origem_id, destino_id, ativo, criado_em)
                select o.id, d.id, :ativo, :agora from armazem o cross join armazem d
                where o.id = :origem and d.id = :destino
                on conflict (origem_id, destino_id) do update set ativo = excluded.ativo
                """).setParameter("origem", alteracao.origemId()).setParameter("destino", alteracao.destinoId())
                .setParameter("ativo", alteracao.ativo()).setParameter("agora", HorarioOperacional.agora()).executeUpdate();
        if (resultado == 0) throw new ConflictException("Uma das unidades não existe.");
    }
}
