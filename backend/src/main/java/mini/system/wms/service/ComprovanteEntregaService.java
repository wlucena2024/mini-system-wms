package mini.system.wms.service;

import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.core.Response;
import org.hibernate.Session;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class ComprovanteEntregaService {
    private static final int LIMITE = 4 * 1024 * 1024;
    public record Cadastro(@NotBlank @Size(max = 120) String recebidoPor, LocalDateTime recebidoEm,
            @NotBlank @Size(max = 5592408) String anexo) {}
    public record Comprovante(long pedidoId, long cargaId, String recebidoPor, LocalDateTime recebidoEm) {}

    private final EntityManager em;

    public ComprovanteEntregaService(EntityManager em) { this.em = em; }

    public List<Comprovante> daCarga(long unidade, long carga) {
        return em.unwrap(Session.class).createNativeQuery("""
                select pedido_id, carga_id, recebido_por, recebido_em from comprovante_entrega
                where armazem_id = :unidade and carga_id = :carga order by pedido_id
                """, Object[].class).setParameter("carga", carga).setParameter("unidade", unidade).getResultList().stream()
                .map(r -> new Comprovante(numero(r[0]), numero(r[1]), (String) r[2], hora(r[3]))).toList();
    }

    public Comprovante salvar(long unidade, long carga, long pedido, String ator, Cadastro dados) {
        var registro = (Object[]) em.createNativeQuery("""
                select c.estado, (select coalesce(ev.ocorrido_em at time zone 'America/Sao_Paulo', ev.registrado_em)
                    from carga_evento ev where ev.armazem_id = c.armazem_id and ev.carga_id = c.id and ev.evento = 'ENTREGA'
                    order by ev.id desc limit 1)
                from carga_transporte c join carga_expedicao x on x.armazem_id = c.armazem_id and x.carga_id = c.id
                join expedicao e on e.armazem_id = x.armazem_id and e.id = x.expedicao_id
                where c.armazem_id = :unidade and c.id = :carga and e.pedido_id = :pedido for update of c
                """).setParameter("unidade", unidade).setParameter("carga", carga).setParameter("pedido", pedido)
                .setMaxResults(1).getSingleResultOrNull();
        if (registro == null) throw new EntityNotFoundException("Pedido não vinculado a esta carga.");
        if (!"ENTREGUE".equals(registro[0])) throw new ConflictException("Registre a entrega da carga antes de anexar o comprovante.");
        LocalDateTime agora = HorarioOperacional.agora();
        LocalDateTime recebido = dados.recebidoEm() == null ? hora(registro[1]) : dados.recebidoEm();
        if (recebido == null || recebido.isAfter(agora)) throw new BusinessException("Informe a data e a hora em que o pedido foi recebido.");
        byte[] arquivo;
        try {
            arquivo = Base64.getDecoder().decode(dados.anexo());
        } catch (IllegalArgumentException erro) {
            throw new BusinessException("O anexo não pôde ser lido.");
        }
        if (arquivo.length > LIMITE) throw new BusinessException("O comprovante pode ter até 4 MB.");
        String tipo = tipo(arquivo);
        String nome = dados.recebidoPor().strip();
        em.createNativeQuery("""
                insert into comprovante_entrega (armazem_id, pedido_id, carga_id, recebido_por, recebido_em,
                    registrado_por, registrado_em, tipo_arquivo, arquivo)
                values (:unidade, :pedido, :carga, :nome, :recebido, :autor, :agora, :tipo, :arquivo)
                on conflict (armazem_id, pedido_id) do update set recebido_por = excluded.recebido_por,
                    recebido_em = excluded.recebido_em, registrado_por = excluded.registrado_por, registrado_em = excluded.registrado_em,
                    tipo_arquivo = excluded.tipo_arquivo, arquivo = excluded.arquivo, carga_id = excluded.carga_id
                """).setParameter("unidade", unidade).setParameter("pedido", pedido).setParameter("carga", carga)
                .setParameter("nome", nome).setParameter("recebido", recebido).setParameter("autor", ator)
                .setParameter("agora", agora).setParameter("tipo", tipo).setParameter("arquivo", arquivo).executeUpdate();
        return new Comprovante(pedido, carga, nome, recebido);
    }

    public Response baixar(long unidade, long carga, long pedido) {
        var r = (Object[]) em.createNativeQuery("""
                select tipo_arquivo, arquivo from comprovante_entrega
                where armazem_id = :unidade and carga_id = :carga and pedido_id = :pedido
                """).setParameter("unidade", unidade).setParameter("carga", carga).setParameter("pedido", pedido)
                .getSingleResultOrNull();
        if (r == null) throw new EntityNotFoundException("Comprovante de entrega não encontrado.");
        String tipo = (String) r[0];
        String extensao = switch (tipo) {
            case "image/png" -> "png";
            case "image/jpeg" -> "jpg";
            default -> "pdf";
        };
        return Response.ok((byte[]) r[1], tipo).header("Content-Disposition", "attachment; filename=entrega." + extensao)
                .header("X-Content-Type-Options", "nosniff").header("Cache-Control", "private, no-store").build();
    }

    private static String tipo(byte[] arquivo) {
        if (comeca(arquivo, 0x25, 0x50, 0x44, 0x46, 0x2d)) return "application/pdf";
        if (comeca(arquivo, 0xff, 0xd8, 0xff)) return "image/jpeg";
        if (comeca(arquivo, 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)) return "image/png";
        throw new BusinessException("Envie um comprovante PDF, JPEG ou PNG.");
    }

    private static boolean comeca(byte[] arquivo, int... assinatura) {
        if (arquivo.length < assinatura.length) return false;
        for (int i = 0; i < assinatura.length; i++) {
            if ((arquivo[i] & 0xff) != assinatura[i]) return false;
        }
        return true;
    }

    private static long numero(Object valor) { return ((Number) valor).longValue(); }
    private static LocalDateTime hora(Object valor) {
        return valor instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) valor;
    }
}
