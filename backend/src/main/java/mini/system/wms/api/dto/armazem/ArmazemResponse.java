package mini.system.wms.api.dto.armazem;

import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.enums.StatusArmazem;
import mini.system.wms.entity.enums.TipoArmazem;
import mini.system.wms.entity.enums.TipoDocumento;

/** Armazem/loja com o resumo de usuarios. {@code documento} vem so com digitos. */
public record ArmazemResponse(
        Long id,
        String slug,
        TipoArmazem tipo,
        TipoDocumento tipoDocumento,
        String documento,
        String nome,
        String nomeFantasia,
        String inscricaoEstadual,
        String inscricaoMunicipal,
        String regimeTributario,
        String cnae,
        String cep,
        String logradouro,
        String numero,
        String complemento,
        String bairro,
        String cidade,
        String uf,
        StatusArmazem status,
        String motivoStatus,
        String supervisorNome,
        String supervisorLogin,
        long totalUsuarios, boolean demonstracao) {

    public static ArmazemResponse from(
            Armazem a, String supervisorNome, String supervisorLogin, long totalUsuarios) {
        return new ArmazemResponse(
                a.id, a.slug, a.tipo, a.tipoDocumento, a.documento, a.nome, a.nomeFantasia,
                a.inscricaoEstadual, a.inscricaoMunicipal, a.regimeTributario, a.cnae,
                a.cep, a.logradouro, a.numero, a.complemento, a.bairro, a.cidade, a.uf,
                a.status, a.motivoStatus, supervisorNome, supervisorLogin, totalUsuarios, a.demonstracao);
    }
}
