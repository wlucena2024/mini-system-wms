package mini.system.wms.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;

import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.CompraLicencas;
import mini.system.wms.entity.ConfiguracaoLicencas;
import mini.system.wms.entity.SaqueLicencas;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.StatusArmazem;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ArmazemRepository;
import mini.system.wms.repository.UsuarioRepository;

@ApplicationScoped
public class LicencasRegistro {
    public record Resumo(String unidade, boolean demonstracao, int contratadas, long utilizadas, long disponiveis,
            BigDecimal precoUnitario, boolean compraDisponivel) {}
    public record Compra(UUID id, String unidade, String solicitante, int quantidade, BigDecimal precoUnitario,
            BigDecimal total, String estado, String linkPagamento, Instant criadoEm) {
        static Compra de(CompraLicencas c) {
            return new Compra(c.id, c.unidade, c.solicitante, c.quantidade, c.precoUnitario,
                    c.total(), c.estado, c.linkPagamento, c.criadoEm);
        }
    }
    record ReservaCompra(CompraLicencas compra, boolean enviar, String nome, String documento) {}
    public record Saque(UUID id, String administrador, String destino, BigDecimal valor, String estado, Instant criadoEm) {
        static Saque de(SaqueLicencas s) {
            return new Saque(s.id, s.administrador, s.destino, s.valor, s.estado, s.criadoEm);
        }
    }
    record ReservaSaque(SaqueLicencas saque, boolean enviar) {}

    private final EntityManager db;
    private final ArmazemRepository armazens;
    private final UsuarioRepository usuarios;
    private final AsaasLicencas asaas;

    public LicencasRegistro(EntityManager db, ArmazemRepository armazens, UsuarioRepository usuarios, AsaasLicencas asaas) {
        this.db = db;
        this.armazens = armazens;
        this.usuarios = usuarios;
        this.asaas = asaas;
    }

    @Transactional
    public Resumo resumo(long unidadeId) {
        return resumo(unidade(unidadeId));
    }

    private Resumo resumo(Armazem unidade) {
        long utilizadas = usuarios.contarLicencasOcupadas(unidade.id);
        BigDecimal preco = preco();
        return new Resumo(unidade.slug, unidade.demonstracao, unidade.limiteLicencas, utilizadas,
                Math.max(0, unidade.limiteLicencas - utilizadas), preco,
                !unidade.demonstracao && unidade.status == StatusArmazem.ATIVO && preco != null && asaas.disponivel());
    }

    @Transactional
    public BigDecimal preco() {
        return configuracao().preco;
    }

    @Transactional
    public BigDecimal alterarPreco(BigDecimal preco) {
        configuracao().preco = preco;
        return preco;
    }

    @Transactional
    public Resumo alterarLimite(long id, int vagas) {
        Armazem unidade = travarUnidade(id);
        if (usuarios.contarLicencasOcupadas(id) > vagas) {
            throw new ConflictException("O limite não pode ser inferior ao número de usuários em uso.");
        }
        unidade.limiteLicencas = vagas;
        return resumo(unidade);
    }

    @Transactional(Transactional.TxType.MANDATORY)
    public void exigirVaga(long id) {
        Armazem unidade = travarUnidade(id);
        if (usuarios.contarLicencasOcupadas(id) >= unidade.limiteLicencas) {
            throw new ConflictException("O limite de licenças da unidade foi atingido. Libere uma vaga ou contrate mais licenças.");
        }
    }

    @Transactional
    public List<Compra> compras(Long unidadeId) {
        var consulta = unidadeId == null
                ? db.createQuery("from CompraLicencas order by criadoEm desc", CompraLicencas.class)
                : db.createQuery("from CompraLicencas where armazemId = :unidade order by criadoEm desc", CompraLicencas.class)
                        .setParameter("unidade", unidadeId);
        return consulta.setMaxResults(50).getResultList().stream().map(Compra::de).toList();
    }

    @Transactional
    public ReservaCompra reservarCompra(Usuario ator, UUID id, int quantidade, BigDecimal precoEsperado) {
        Armazem unidade = travarUnidade(ator.armazem.id);
        CompraLicencas existente = db.find(CompraLicencas.class, id);
        if (existente != null) {
            if (!unidade.id.equals(existente.armazemId)) throw compraAusente();
            if (existente.quantidade != quantidade || existente.precoUnitario.compareTo(precoEsperado) != 0) {
                throw new ConflictException("Esta cobrança já foi solicitada com outros dados.");
            }
            return new ReservaCompra(existente, false, null, null);
        }
        BigDecimal preco = preco();
        if (unidade.demonstracao || unidade.status != StatusArmazem.ATIVO || preco == null || !asaas.disponivel()) {
            throw new ConflictException("O faturamento de licenças está indisponível para esta unidade.");
        }
        if (preco.compareTo(precoEsperado) != 0) throw new ConflictException("O preço mudou. Atualize a página para conferir o novo valor.");
        if (db.createQuery("select count(c) from CompraLicencas c where c.armazemId = :id and c.estado = 'GERANDO'", Long.class)
                .setParameter("id", unidade.id).getSingleResult() > 0) {
            throw new ConflictException("Já existe uma cobrança em conciliação. Consulte a situação no histórico de compras.");
        }
        CompraLicencas nova = new CompraLicencas();
        nova.id = id;
        nova.armazemId = unidade.id;
        nova.unidade = unidade.slug;
        nova.solicitante = ator.login;
        nova.quantidade = quantidade;
        nova.precoUnitario = preco;
        nova.criadoEm = Instant.now();
        nova.estado = "GERANDO";
        db.persist(nova);
        return new ReservaCompra(nova, true, unidade.nome, unidade.documento);
    }

    @Transactional
    public CompraLicencas buscarCompra(UUID id, Long unidadeId) {
        CompraLicencas compra = db.find(CompraLicencas.class, id);
        if (compra == null || (unidadeId != null && !unidadeId.equals(compra.armazemId))) throw compraAusente();
        return compra;
    }

    public UUID compraPorPagamento(String pagamentoId) {
        return db.createQuery("select id from CompraLicencas where pagamentoId = :id", UUID.class)
                .setParameter("id", pagamentoId).setMaxResults(1).getResultList().stream().findFirst().orElse(null);
    }

    @Transactional
    public Compra confirmarCompra(UUID id, JsonNode pagamento) {
        var compra = db.find(CompraLicencas.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (compra == null) return null;
        String pagamentoId = AsaasLicencas.idValido(pagamento.path("id").asText());
        var valor = pagamento.path("value");
        if (!(AsaasLicencas.COMPRA + id).equals(pagamento.path("externalReference").asText())
                || !valor.isNumber() || compra.total().compareTo(valor.decimalValue()) != 0
                || !"PIX".equals(pagamento.path("billingType").asText())
                || (compra.pagamentoId != null && !compra.pagamentoId.equals(pagamentoId))) {
            throw new ConflictException("A cobrança não corresponde à compra de licenças registrada.");
        }
        compra.pagamentoId = pagamentoId;
        String link = AsaasLicencas.linkSeguro(pagamento.path("invoiceUrl").asText());
        if (link != null) compra.linkPagamento = link;
        String estado = pagamento.path("status").asText();
        if ("REFUNDED".equals(estado)) {
            compra.estado = "ESTORNADA";
            if (compra.vagasAplicadas && compra.armazemId != null) {
                Armazem unidade = travarUnidade(compra.armazemId);
                int limite = unidade.limiteLicencas - compra.quantidade;
                if (limite >= 1 && usuarios.contarLicencasOcupadas(unidade.id) <= limite) {
                    unidade.limiteLicencas = limite;
                    compra.vagasAplicadas = false;
                } else compra.estado = "ESTORNO_PENDENTE";
            }
        } else if ("RECEIVED".equals(estado) && !compra.vagasAplicadas && !"ESTORNADA".equals(compra.estado)) {
            if (compra.armazemId != null) {
                Armazem unidade = travarUnidade(compra.armazemId);
                unidade.limiteLicencas = Math.addExact(unidade.limiteLicencas, compra.quantidade);
                compra.vagasAplicadas = true;
            }
            compra.estado = "PAGA";
        } else if (!List.of("PAGA", "ESTORNADA", "ESTORNO_PENDENTE").contains(compra.estado)) {
            compra.estado = pagamento.path("deleted").asBoolean() ? "CANCELADA" : switch (estado) {
                case "OVERDUE" -> "VENCIDA";
                case "CONFIRMED", "AWAITING_RISK_ANALYSIS" -> "EM_ANALISE";
                default -> "PENDENTE";
            };
        }
        return Compra.de(compra);
    }

    @Transactional
    public void falharCompra(UUID id) {
        var compra = db.find(CompraLicencas.class, id, LockModeType.PESSIMISTIC_WRITE);
        if ("GERANDO".equals(compra.estado)) compra.estado = "FALHA";
    }

    @Transactional
    public List<Saque> saques() {
        return db.createQuery("from SaqueLicencas order by criadoEm desc", SaqueLicencas.class)
                .setMaxResults(50).getResultList().stream().map(Saque::de).toList();
    }

    @Transactional
    public ReservaSaque reservarSaque(String administrador, UUID id, BigDecimal valor, String destino) {
        db.find(ConfiguracaoLicencas.class, 1, LockModeType.PESSIMISTIC_WRITE);
        var existente = db.find(SaqueLicencas.class, id);
        if (existente != null) {
            if (!existente.destino.equals(destino) || existente.valor.compareTo(valor) != 0) {
                throw new ConflictException("Esta transferência já foi solicitada com outros dados.");
            }
            return new ReservaSaque(existente, false);
        }
        if (db.createQuery("select count(s) from SaqueLicencas s where s.estado = 'ENVIANDO'", Long.class)
                .getSingleResult() > 0) {
            throw new ConflictException("Existe uma transferência em conciliação. Consulte sua situação antes de iniciar outra.");
        }
        SaqueLicencas novo = new SaqueLicencas();
        novo.id = id;
        novo.administrador = administrador;
        novo.destino = destino;
        novo.valor = valor;
        novo.criadoEm = Instant.now();
        novo.estado = "ENVIANDO";
        db.persist(novo);
        return new ReservaSaque(novo, true);
    }

    @Transactional
    public SaqueLicencas buscarSaque(UUID id) {
        var saque = db.find(SaqueLicencas.class, id);
        if (saque == null) throw new EntityNotFoundException("Transferência não encontrada.");
        return saque;
    }

    public UUID saquePorTransferencia(String transferenciaId) {
        return db.createQuery("select id from SaqueLicencas where transferenciaId = :id", UUID.class)
                .setParameter("id", transferenciaId).setMaxResults(1).getResultList().stream().findFirst().orElse(null);
    }

    @Transactional
    public Saque confirmarSaque(UUID id, JsonNode transferencia) {
        var saque = db.find(SaqueLicencas.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (saque == null) return null;
        String transferenciaId = AsaasLicencas.idValido(transferencia.path("id").asText());
        var valor = transferencia.path("value");
        if (!(AsaasLicencas.SAQUE + id).equals(transferencia.path("externalReference").asText())
                || !valor.isNumber() || saque.valor.compareTo(valor.decimalValue()) != 0
                || (saque.transferenciaId != null && !saque.transferenciaId.equals(transferenciaId))) {
            throw new ConflictException("A transferência não corresponde ao repasse registrado.");
        }
        saque.transferenciaId = transferenciaId;
        if (!List.of("CONCLUIDA", "CANCELADA", "FALHA").contains(saque.estado)) {
            saque.estado = switch (transferencia.path("status").asText()) {
                case "DONE" -> "CONCLUIDA";
                case "FAILED" -> "FALHA";
                case "CANCELLED" -> "CANCELADA";
                default -> "PROCESSANDO";
            };
        }
        return Saque.de(saque);
    }

    @Transactional
    public void falharSaque(UUID id) {
        var saque = db.find(SaqueLicencas.class, id, LockModeType.PESSIMISTIC_WRITE);
        if ("ENVIANDO".equals(saque.estado)) saque.estado = "FALHA";
    }

    private ConfiguracaoLicencas configuracao() {
        return db.find(ConfiguracaoLicencas.class, 1);
    }

    private Armazem unidade(long id) {
        return armazens.findByIdOptional(id).orElseThrow(() -> new EntityNotFoundException("Unidade não encontrada."));
    }

    private Armazem travarUnidade(long id) {
        Armazem unidade = unidade(id);
        db.refresh(unidade, LockModeType.PESSIMISTIC_WRITE);
        return unidade;
    }

    private static EntityNotFoundException compraAusente() {
        return new EntityNotFoundException("Compra de licenças não encontrada.");
    }
}
