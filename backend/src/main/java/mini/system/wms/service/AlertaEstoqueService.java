package mini.system.wms.service;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import mini.system.wms.entity.AlertaEstoque;
import mini.system.wms.entity.Produto;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.AlertaEstoqueRepository;
import mini.system.wms.repository.ProdutoRepository;

/**
 * Serviço de alertas de estoque baixo. O método {@link #avaliar} registra um
 * alerta apenas na movimentação que CRUZA o limite (AC-9), evitando spam de
 * alertas em movimentações consecutivas já abaixo do mínimo.
 */
@ApplicationScoped
public class AlertaEstoqueService {

    private final AlertaEstoqueRepository alertaRepository;
    private final ProdutoRepository produtoRepository;
    private final EstrategiaService estrategiaService;

    public AlertaEstoqueService(AlertaEstoqueRepository alertaRepository,
            ProdutoRepository produtoRepository,
            EstrategiaService estrategiaService) {
        this.alertaRepository = alertaRepository;
        this.produtoRepository = produtoRepository;
        this.estrategiaService = estrategiaService;
    }

    /**
     * Avalia, após uma RESERVA/SAIDA, se o saldo disponível cruzou o limite do
     * estoque mínimo do produto. Registra exatamente um {@link AlertaEstoque}
     * somente quando {@code dispAntes > estoqueMinimo} E
     * {@code dispDepois <= estoqueMinimo}, e apenas se o alerta estiver ativo na
     * estratégia de estoque. Caso contrário, nada é inserido.
     */
    @Transactional
    public void avaliar(Produto produto, int dispAntes, int dispDepois) {
        if (!estrategiaService.getEstoque().alertaBaixoEstoqueAtivo) {
            return;
        }
        int minimo = produto.estoqueMinimo;
        boolean cruzou = dispAntes > minimo && dispDepois <= minimo;
        if (!cruzou) {
            return;
        }
        AlertaEstoque alerta = new AlertaEstoque();
        alerta.produto = produto;
        alerta.saldoNoMomento = dispDepois;
        alerta.estoqueMinimo = minimo;
        alerta.dataHora = LocalDateTime.now();
        alerta.lido = false;
        alertaRepository.persist(alerta);
    }

    /**
     * Lista os alertas ainda não lidos (mais recentes primeiro).
     */
    public List<AlertaEstoque> listarNaoLidos() {
        return alertaRepository.findUnread();
    }

    /**
     * Marca um alerta como lido. Id inexistente -> {@link EntityNotFoundException}.
     */
    @Transactional
    public AlertaEstoque marcarLido(Long id) {
        AlertaEstoque alerta = alertaRepository.findById(id);
        if (alerta == null) {
            throw new EntityNotFoundException("Alerta não encontrado: " + id);
        }
        alerta.lido = true;
        return alerta;
    }

    /**
     * Lista os produtos atualmente em estoque baixo (saldo disponível no limite
     * ou abaixo do mínimo), independente do histórico de alertas.
     */
    public List<Produto> listarProdutosBaixoEstoque() {
        return produtoRepository.findLowStock();
    }
}
