package mini.system.wms.service;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import jakarta.enterprise.context.ApplicationScoped;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.repository.ProdutoEmbalagemRepository;

@ApplicationScoped
public class ImportacaoNfeService {
    private static final String NS = "http://www.portalfiscal.inf.br/nfe";

    public record Item(Long produtoId, String codigoNota, String descricao, String gtin,
            BigDecimal quantidade, BigDecimal custoUnitario, String codigoLote, LocalDate validade) {}
    public record Previa(String chave, LocalDate data, String fornecedor, Long fornecedorId, List<Item> itens) {}

    private final ProdutoEmbalagemRepository embalagens;
    private final DadosMestresService entidades;

    public ImportacaoNfeService(ProdutoEmbalagemRepository embalagens, DadosMestresService entidades) {
        this.embalagens = embalagens;
        this.entidades = entidades;
    }

    public Previa importar(String conteudo) {
        if (conteudo == null || conteudo.isBlank() || conteudo.length() > 1024 * 1024) {
            throw new BusinessException("Envie um XML de NF-e de até 1 MB.");
        }
        Element raiz = lerXml(conteudo);
        Element nota = "nfeProc".equals(raiz.getLocalName()) ? filho(raiz, "NFe") : raiz;
        Element info = filho(nota, "infNFe");
        if (info == null || !NS.equals(nota.getNamespaceURI()) || !"NFe".equals(nota.getLocalName())
                || !info.getAttribute("Id").matches("NFe[0-9]{44}")) {
            throw new BusinessException("O arquivo deve conter uma NF-e com chave de 44 dígitos.");
        }
        var emissor = filho(info, "emit");
        var identificacao = filho(info, "ide");
        String fornecedor = texto(emissor, "xNome");
        String emissao = texto(identificacao, "dhEmi");
        if (emissao.isEmpty()) emissao = texto(identificacao, "dEmi");
        if (fornecedor.isEmpty() || emissao.length() < 10) throw new BusinessException("Informe emitente e data no XML da NF-e.");
        LocalDate data = data(emissao.substring(0, 10));
        String documento = texto(emissor, "CNPJ");
        if (documento.isEmpty()) documento = texto(emissor, "CPF");
        Long fornecedorId = fornecedor(documento);
        var itens = new ArrayList<Item>();
        for (var detalhe : filhos(info, "det")) {
            try {
                itens.addAll(itens(filho(detalhe, "prod")));
            } catch (BusinessException e) {
                throw new BusinessException("Item " + detalhe.getAttribute("nItem") + " da NF-e. " + e.getMessage());
            }
        }
        if (itens.isEmpty() || itens.size() > 1000) throw new BusinessException("A NF-e deve gerar entre 1 e 1.000 itens de recebimento.");
        return new Previa(info.getAttribute("Id").substring(3), data, fornecedor, fornecedorId, itens);
    }

    private List<Item> itens(Element produtoXml) {
        String sku = texto(produtoXml, "cProd");
        String descricao = texto(produtoXml, "xProd");
        String gtinFiscal = texto(produtoXml, "cEAN");
        String gtin = gtinFiscal.matches("[0-9]{8}|[0-9]{12,14}") ? gtinFiscal : null;
        var embalagem = gtin == null ? null : embalagens.find("ean13 = ?1 and produto.ativo and not codigoInterno", gtin)
                .firstResultOptional().orElse(null);
        Long produtoId = embalagem == null ? null : embalagem.produto.id;
        BigDecimal fator = BigDecimal.valueOf(embalagem == null ? 1 : embalagem.fatorConversao);
        var quantidade = decimal(texto(produtoXml, "qCom"), "quantidade");
        var custo = decimal(texto(produtoXml, "vUnCom"), "valor unitário").divide(fator, 6, RoundingMode.HALF_UP);
        if (quantidade.signum() <= 0) throw new BusinessException("A quantidade comercial deve ser positiva.");
        var rastros = filhos(produtoXml, "rastro");
        if (rastros.isEmpty() || (embalagem != null && !embalagem.produto.controlaLote)) {
            return List.of(new Item(produtoId, sku, descricao, gtin, quantidade.multiply(fator), custo, null, null));
        }
        var itens = new ArrayList<Item>();
        BigDecimal somada = BigDecimal.ZERO;
        for (var rastro : rastros) {
            String lote = texto(rastro, "nLote");
            var validade = data(texto(rastro, "dVal"));
            var parcial = decimal(texto(rastro, "qLote"), "quantidade do lote");
            if (lote.isEmpty() || lote.length() > 60 || parcial.signum() <= 0) throw new BusinessException("Confira os dados de rastreio.");
            somada = somada.add(parcial);
            itens.add(new Item(produtoId, sku, descricao, gtin, parcial.multiply(fator), custo, lote, validade));
        }
        if (somada.compareTo(quantidade) != 0) throw new BusinessException("A soma dos lotes deve corresponder à quantidade do item.");
        return itens;
    }

    private Long fornecedor(String documento) {
        if (!documento.matches("[0-9]{11}|[0-9]{14}")) return null;
        return entidades.listar(DadosMestresService.Papel.FORNECEDOR, documento, 0).stream()
                .filter(entidade -> entidade.ativo() && Objects.equals(entidade.documento(), documento))
                .map(DadosMestresService.Entidade::id).findFirst().orElse(null);
    }

    private static Element lerXml(String conteudo) {
        try {
            var fabrica = DocumentBuilderFactory.newDefaultNSInstance();
            fabrica.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            fabrica.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            fabrica.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            fabrica.setXIncludeAware(false);
            var leitor = fabrica.newDocumentBuilder();
            leitor.setErrorHandler(new org.xml.sax.helpers.DefaultHandler());
            String xml = conteudo.startsWith("\uFEFF") ? conteudo.substring(1) : conteudo;
            return leitor.parse(new InputSource(new StringReader(xml.stripLeading()))).getDocumentElement();
        } catch (IOException | SAXException e) {
            throw new BusinessException("Não foi possível ler o XML da NF-e.");
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException("Configuração do leitor XML indisponível.", e);
        }
    }

    private static BigDecimal decimal(String valor, String campo) {
        if (!valor.matches("[0-9]{1,15}(\\.[0-9]{1,10})?")) throw new BusinessException("Confira o campo de " + campo + ".");
        return new BigDecimal(valor);
    }

    private static LocalDate data(String valor) {
        try {
            return LocalDate.parse(valor);
        } catch (DateTimeParseException e) {
            throw new BusinessException("Confira a data e a validade no XML da NF-e.");
        }
    }

    private static String texto(Element pai, String nome) {
        var elemento = filho(pai, nome);
        return elemento == null ? "" : elemento.getTextContent().strip();
    }

    private static Element filho(Element pai, String nome) {
        var elementos = filhos(pai, nome);
        return elementos.isEmpty() ? null : elementos.getFirst();
    }

    private static List<Element> filhos(Element pai, String nome) {
        var elementos = new ArrayList<Element>();
        if (pai == null) return elementos;
        for (var no = pai.getFirstChild(); no != null; no = no.getNextSibling()) {
            if (no instanceof Element elemento && NS.equals(elemento.getNamespaceURI()) && nome.equals(elemento.getLocalName())) {
                elementos.add(elemento);
            }
        }
        return elementos;
    }
}
