package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.Estoque;
import com.mycompany.appfilomena.database.Estoque.ResumoAcertoHistorico;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

public final class HistoricoAcertosController {
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    @FXML private ComboBox<String> funcionario;
    @FXML private ListView<ResumoAcertoHistorico> listaAcertos;
    @FXML private VBox relatorio;
    @FXML private ScrollPane rolagem;
    private List<ResumoAcertoHistorico> todos = List.of();

    private static String reais(long valor) {
        return String.format(Locale.forLanguageTag("pt-BR"), "R$ %,.2f", BigDecimal.valueOf(valor, 2));
    }

    private static Label texto(String valor, String estilo) {
        Label l = new Label(valor);
        l.getStyleClass().add(estilo);
        l.setWrapText(true);
        return l;
    }

    static HBox quantidade(String valor, boolean arredondado) {
        HBox caixa = new HBox(3, new Label(valor));
        caixa.setAlignment(Pos.CENTER_LEFT);
        if (arredondado) caixa.getChildren().add(texto("*", "asterisco"));
        return caixa;
    }

    private static HBox linha(Region descricao, long valor, String estilo) {
        HBox.setHgrow(descricao, Priority.ALWAYS);
        descricao.setMaxWidth(Double.MAX_VALUE);
        Label total = texto(reais(valor), estilo);
        total.setMinWidth(Region.USE_PREF_SIZE);
        HBox linha = new HBox(8, descricao, total);
        linha.setAlignment(Pos.CENTER_LEFT);
        return linha;
    }

    @FXML private void initialize() {
        listaAcertos.setPlaceholder(new Label("Nenhum acerto neste período."));
        listaAcertos.setCellFactory(l -> new ListCell<>() {
            @Override protected void updateItem(ResumoAcertoHistorico h, boolean vazio) {
                super.updateItem(h, vazio);
                setGraphic(null);
                if (vazio || h == null) return;
                VBox info = new VBox(3, texto(DATA.format(h.totais.data), "forte"), texto(h.funcionario, "descricao"),
                        texto("#" + h.id + (h.hora == null ? "" : " • " + h.hora), "identificador"));
                HBox card = linha(info, h.totais.recebidoCentavos, "forte");
                card.getStyleClass().add("fechamento");
                card.prefWidthProperty().bind(l.widthProperty().subtract(28));
                setGraphic(card);
            }
        });
        listaAcertos.getSelectionModel().selectedItemProperty().addListener((o,a,h) -> mostrar(h));
    }

    void atualizar() {
        try {
            String anterior = funcionario.getValue();
            todos = Estoque.historicoAcertos(LocalDate.now());
            funcionario.getItems().setAll("Todos");
            funcionario.getItems().addAll(Estoque.funcionarios());
            funcionario.getSelectionModel().select(Math.max(0, funcionario.getItems().indexOf(anterior)));
            filtrar();
        } catch (SQLException ex) {
            todos = List.of();
            filtrar();
            TelaInicialController.erro(ex);
        }
    }

    @FXML private void filtrar() {
        listaAcertos.getSelectionModel().clearSelection();
        listaAcertos.getItems().clear();
        for (var h : todos)
            if (funcionario.getSelectionModel().getSelectedIndex() <= 0 || h.funcionario.equals(funcionario.getValue()))
                listaAcertos.getItems().add(h);
        mostrar(null);
    }

    private VBox card(String titulo, long valor, String estilo) {
        VBox bloco = new VBox(4, texto(titulo, "legenda"), texto(reais(valor), estilo));
        bloco.getStyleClass().add("mini-acerto");
        bloco.setPrefWidth(1);
        bloco.setMinWidth(0);
        HBox.setHgrow(bloco, Priority.ALWAYS);
        return bloco;
    }

    private void mostrar(ResumoAcertoHistorico h) {
        var itens = relatorio.getChildren();
        itens.clear();
        rolagem.setVvalue(0);
        if (h == null) {
            itens.add(texto("Selecione um acerto na lista ao lado para visualizar todos os detalhes.", "descricao"));
            return;
        }
        var p = h.totais;
        itens.add(texto("Acerto #" + h.id + " • " + h.funcionario + " • " + DATA.format(p.data)
                + (h.hora == null ? "" : " às " + h.hora), "forte"));
        itens.add(new HBox(6, card("Total recebido na rua", p.recebidoCentavos, "positivo"),
                card("Venda de produtos", p.centavos, "forte"), card("Gastos", p.gastosCentavos, "negativo")));
        itens.add(new HBox(6, card("Produtos − Gastos", p.liquidoCentavos, p.liquidoCentavos < 0 ? "negativo" : "positivo"),
                card("Diferença", p.diferencaCentavos, ResumoFuncionariosController.cor(p.diferencaCentavos))));
        if (h.detalhado) {
            itens.add(texto("Valores recebidos na rua (R$)", "forte"));
            h.recebimentos.forEach((nome, valor) -> itens.add(linha(new Label(nome), valor, "positivo")));
            itens.add(linha(texto("Total recebido na rua", "forte"), p.recebidoCentavos, "positivo"));
        } else {
            itens.add(texto("Detalhamento de recebimentos/gastos não registrado neste acerto antigo.", "legenda"));
        }
        itens.addAll(new Separator(), texto("Produtos vendidos", "forte"));
        for (var produto : p.produtosOrdenados()) {
            Label nome = texto(produto.nome, "descricao");
            nome.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(nome, Priority.ALWAYS);
            HBox qtd = quantidade(Estoque.quantidade(produto.mil), produto.arredondado);
            qtd.getChildren().add(new Label(produto.unidade));
            qtd.setMinWidth(Region.USE_PREF_SIZE);
            itens.add(linha(new HBox(8, nome, qtd), produto.centavos, "forte"));
        }
        itens.add(linha(texto("Total Venda de produtos", "forte"), p.centavos, "forte"));
        if (h.detalhado) {
            itens.addAll(new Separator(), texto("Gastos", "forte"));
            if (h.gastos.isEmpty()) itens.add(texto("Nenhum gasto lançado neste acerto.", "legenda"));
            for (var g : h.gastos) itens.add(linha(texto(g.motivo, "descricao"), g.valorCentavos, "negativo"));
            itens.add(linha(texto("Total Gastos", "forte"), p.gastosCentavos, "negativo"));
        }
    }
}
