package mini.system.wms.api.dto.armazem;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import mini.system.wms.entity.enums.TipoArmazem;
import mini.system.wms.entity.enums.TipoDocumento;

/**
 * Cadastro/edicao de armazem ou loja. Para CPF, {@code nome} e o nome completo; para
 * CNPJ, a razao social (os campos fiscais sao opcionais e ignorados para CPF).
 * {@code supervisor} e obrigatorio apenas no cadastro (todo armazem tem um supervisor).
 */
public record ArmazemRequest(
        @NotNull(message = "Informe o tipo.") TipoArmazem tipo,
        @NotNull(message = "Informe CPF ou CNPJ.") TipoDocumento tipoDocumento,
        @NotBlank(message = "Informe o documento.") String documento,
        @NotBlank(message = "Informe o nome.") @Size(max = 200) String nome,
        @Size(max = 200) String nomeFantasia,
        @Size(max = 30) String inscricaoEstadual,
        @Size(max = 30) String inscricaoMunicipal,
        @Size(max = 40) String regimeTributario,
        @Size(max = 20) String cnae,
        @NotBlank(message = "Informe o CEP.") String cep,
        @NotBlank(message = "Informe o logradouro.") @Size(max = 200) String logradouro,
        @NotBlank(message = "Informe o número.") @Size(max = 20) String numero,
        @Size(max = 100) String complemento,
        @NotBlank(message = "Informe o bairro.") @Size(max = 100) String bairro,
        @NotBlank(message = "Informe a cidade.") @Size(max = 100) String cidade,
        @NotBlank(message = "Informe a UF.") @Size(min = 2, max = 2, message = "A UF deve ter 2 letras.") String uf,
        @Valid SupervisorRequest supervisor,
        @Size(max = 200) String slug) {

    /** Usuario supervisor criado junto com o armazem. */
    public record SupervisorRequest(
            @NotBlank(message = "Informe o nome do supervisor.") @Size(max = 150) String nome,
            @NotBlank(message = "Informe o login do supervisor.") @Size(max = 60) String login,
            @NotBlank(message = "Informe a senha do supervisor.")
            @Size(min = 8, max = 72, message = "A senha deve ter de 8 a 72 caracteres.") String senha) {
    }
}
