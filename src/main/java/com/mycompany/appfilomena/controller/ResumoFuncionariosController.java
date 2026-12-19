package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.Estoque;
import com.mycompany.appfilomena.database.Estoque.*;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.*;

public final class ResumoFuncionariosController {
    private static final Locale BR = Locale.forLanguageTag("pt-BR");
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter MES = DateTimeFormatter.ofPattern("MMMM/yyyy", BR);
    private final NumberFormat moeda = NumberFormat.getCurrencyInstance(BR);

    @FXML private DatePicker referencia;
    @FXML private ComboBox<String> periodo;
    @FXML private Label intervalo, titulo, semana, mes, totais;
    @FXML private TableView<ResumoFuncionario> pessoas;
    @FXML private TableView<ProdutoVendido> detalhes;
    @FXML private TableView<String> produtos;
    private ResumoFuncionario geral;

    private java.util.function.Consumer<String> aoExcluir;

    void aoExcluir(java.util.function.Consumer<String> acao) {
        aoExcluir = acao;
    }

    @FXML private void excluirFuncionario() {
        var pessoa = pessoas.getSelectionModel().getSelectedItem();
        if (pessoa == null) {
            TelaInicialController.erro(new IllegalArgumentException("Selecione um funcionário na tabela."));
            return;
        }
        if (!TelaInicialController.confirmar("Excluir permanentemente o funcionário " + pessoa.nome + "?")) return;
        try {
            Estoque.excluirFuncionario(pessoa.nome);
            aoExcluir.accept(pessoa.nome);
            atualizar();
        } catch (SQLException ex) {
            TelaInicialController.erro(ex);
        }
    }

    @FXML private void initialize() {
        referencia.setConverter(new javafx.util.converter.LocalDateStringConverter(DATA, DATA));
        referencia.setValue(LocalDate.now());
        periodo.getItems().setAll("Semana", "Mês");
        periodo.getSelectionModel().selectFirst();
        for (TableView<?> tabela : List.of(pessoas, detalhes, produtos)) {
            tabela.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
            tabela.setPlaceholder(new Label("Sem registros neste período"));
        }
        coluna(pessoas, "Funcionário", 220, f -> f.nome, null);
        coluna(pessoas, "Acertos (Sem.)", 136, f -> f.semana.acertos, Object::toString);
        coluna(pessoas, "Total Semana (R$)", 165, f -> f.semana.centavos, this::reais);
        coluna(pessoas, "Acertos (Mês)", 124, f -> f.mes.acertos, Object::toString);
        coluna(pessoas, "Total Mês (R$)", 155, f -> f.mes.centavos, this::reais);
        pessoas.getSelectionModel().selectedItemProperty().addListener((obs, antes, atual) -> detalhar());

        coluna(detalhes, "Produto", 300, p -> p.nome, null);
        coluna(detalhes, "Unidade", 120, p -> p.unidade, null);
        coluna(detalhes, "Qtd. vendida", 180, p -> p.mil, Estoque::quantidade);
        coluna(detalhes, "Valor (R$)", 180, p -> p.centavos, this::reais);

        coluna(produtos, "Produto", 185, k -> item(k).nome, null);
        coluna(produtos, "Unidade", 86, k -> item(k).unidade, null);
        colunasPeriodo("semana", g -> g.semana);
        colunasPeriodo("mês", g -> g.mes);
    }

    private ProdutoVendido item(String chave) {
        return geral.semana.produtos.getOrDefault(chave, geral.mes.produtos.get(chave));
    }

    private void colunasPeriodo(String nome, Function<ResumoFuncionario, Periodo> obter) {
        Function<String, ProdutoVendido> buscar = chave -> obter.apply(geral).produtos.get(chave);
        coluna(produtos, "Qtd. " + nome, 112, k -> buscar.apply(k) == null ? 0L : buscar.apply(k).mil,
                Estoque::quantidade);
        coluna(produtos, "Valor " + nome + " (R$)", 147,
                k -> buscar.apply(k) == null ? 0L : buscar.apply(k).centavos, this::reais);
    }

    private <T,V> void coluna(TableView<T> tabela, String nome, int largura,
                              Function<T,V> valor, Function<V,String> formato) {
        TableColumn<T,V> coluna = new TableColumn<>(nome);
        coluna.setPrefWidth(largura);
        coluna.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(valor.apply(c.getValue())));
        if (formato != null) coluna.setCellFactory(c -> new TableCell<T,V>() {
            { getStyleClass().add("numero"); }
            @Override protected void updateItem(V item, boolean vazio) {
                super.updateItem(item, vazio);
                setText(vazio || item == null ? null : formato.apply(item));
            }
        });
        tabela.getColumns().add(coluna);
    }

    private String reais(long valor) {
        return moeda.format(BigDecimal.valueOf(valor, 2));
    }

    private String card(Periodo dados) {
        return reais(dados.centavos) + "  •  " + dados.acertos + (dados.acertos == 1 ? " acerto" : " acertos");
    }

    @FXML private void hoje() {
        referencia.setValue(LocalDate.now());
    }

    @FXML void atualizar() {
        try {
            var resumo = Estoque.resumoVendas(referencia.getValue());
            intervalo.setText("Semana: " + DATA.format(resumo.segunda) + " a " + DATA.format(resumo.domingo)
                    + "   •   Mês: " + MES.format(resumo.inicioMes));
            var anterior = pessoas.getSelectionModel().getSelectedItem();
            pessoas.getItems().setAll(resumo.funcionarios.values());
            pessoas.sort();
            pessoas.getSelectionModel().selectFirst();
            if (anterior != null) pessoas.getItems().stream().filter(f -> f.nome.equals(anterior.nome))
                    .findFirst().ifPresent(pessoas.getSelectionModel()::select);
            detalhar();

            produtos.getItems().clear();
            geral = resumo.geral;
            semana.setText(card(geral.semana));
            mes.setText(card(geral.mes));
            Set<String> chaves = new LinkedHashSet<>(geral.semana.produtos.keySet());
            chaves.addAll(geral.mes.produtos.keySet());
            produtos.getItems().setAll(chaves);
            produtos.getItems().sort(Comparator.comparingLong(k -> item(k).posicao));
            produtos.sort();
            produtos.refresh();
            totais.setText("Total da semana: " + reais(geral.semana.centavos)
                    + "       Total do mês: " + reais(geral.mes.centavos));
        } catch (SQLException | ArithmeticException ex) {
            intervalo.setText("Não foi possível consultar este período.");
            pessoas.getItems().clear();
            produtos.getItems().clear();
            semana.setText("—");
            mes.setText("—");
            totais.setText("—");
            TelaInicialController.erro(ex);
        }
    }

    @FXML private void detalhar() {
        var pessoa = pessoas.getSelectionModel().getSelectedItem();
        detalhes.getItems().clear();
        titulo.setText(pessoa == null ? "Selecione um funcionário" : "Produtos vendidos • " + pessoa.nome);
        if (pessoa != null) {
            Periodo dados = periodo.getSelectionModel().getSelectedIndex() == 0 ? pessoa.semana : pessoa.mes;
            detalhes.getItems().setAll(dados.produtos.values());
            detalhes.getItems().sort(Comparator.comparingLong(p -> p.posicao));
            detalhes.sort();
        }
    }
}
