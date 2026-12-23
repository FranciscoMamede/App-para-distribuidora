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
    @FXML private ComboBox<String> periodo, filtro;
    @FXML private TableView<Periodo> dias;
    @FXML private Label totalDias, liquidoDias, difDias, difSemana, difMes, rodapeSemana, rodapeMes;
    private ResumoVendas dados;
    private boolean atualizando;
    private boolean detalheDoFiltro;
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
        for (TableView<?> tabela : List.of(pessoas, detalhes, produtos, dias)) {
            tabela.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
            tabela.setPlaceholder(new Label("Sem registros neste período"));
        }
        coluna(pessoas, "Funcionário", 164, f -> f.nome, null);
        coluna(pessoas, "Acertos (Sem.)", 101, f -> f.semana.acertos, Object::toString);
        coluna(pessoas, "Venda de produtos (Sem.)", 145, f -> f.semana.centavos, this::reais);
        dinheiro(pessoas, "Diferença (Sem.)", 132, f -> f.semana.diferencaCentavos, null);
        coluna(pessoas, "Acertos (Mês)", 100, f -> f.mes.acertos, Object::toString);
        coluna(pessoas, "Venda de produtos (Mês)", 130, f -> f.mes.centavos, this::reais);
        dinheiro(pessoas, "Diferença (Mês)", 128, f -> f.mes.diferencaCentavos, null);
        pessoas.getSelectionModel().selectedItemProperty().addListener((obs, antes, atual) -> {
            detalheDoFiltro = false;
            detalhar();
        });

        coluna(dias, "Dia", 162, d -> d.rotulo, null);
        coluna(dias, "Acertos", 72, d -> d.acertos, Object::toString);
        dinheiro(dias, "Total recebido na rua", 140, d -> d.recebidoCentavos, "positivo");
        coluna(dias, "Venda de produtos", 130, d -> d.centavos, this::reais);
        dinheiro(dias, "Gastos", 110, d -> d.gastosCentavos, "negativo");
        dinheiro(dias, "Produtos − Gastos", 135, d -> d.liquidoCentavos, "liquido");
        dinheiro(dias, "Diferença\n(Rua − [Prod.\n− Gastos])", 160, d -> d.diferencaCentavos, null);
        dias.getColumns().forEach(col -> col.setSortable(false));
        dias.getColumns().get(0).getStyleClass().add("dia");
        dias.getColumns().get(0).setMinWidth(124);
        dias.getColumns().get(6).setMinWidth(125);
        dias.setRowFactory(tabela -> {
            TableRow<Periodo> linha = new TableRow<>() {
                @Override protected void updateItem(Periodo dia, boolean vazio) {
                    super.updateItem(dia, vazio);
                    getStyleClass().remove("referencia");
                    if (!vazio && dia != null && dia.data.equals(referencia.getValue()))
                        getStyleClass().add("referencia");
                }
            };
            linha.setOnMouseClicked(e -> {
                if (!linha.isEmpty()) mostrarDia(linha.getItem());
            });
            return linha;
        });
        dias.getSelectionModel().selectedItemProperty().addListener((obs, antes, dia) -> {
            if (dia != null && !atualizando) mostrarDia(dia);
        });

        coluna(detalhes, "Produto", 300, p -> p.nome, null);
        coluna(detalhes, "Unidade", 120, p -> p.unidade, null);
        quantidades(detalhes, "Qtd. vendida", 180, p -> p);
        coluna(detalhes, "Valor (R$)", 180, p -> p.centavos, this::reais);

        coluna(produtos, "Produto", 215, k -> item(k).nome, null).setMinWidth(164);
        produtos.getStyleClass().add("consolidado");
        coluna(produtos, "Unidade", 86, k -> item(k).unidade, null).setMinWidth(90);
        colunasPeriodo("semana", g -> g.semana);
        colunasPeriodo("mês", g -> g.mes);
    }

    private ProdutoVendido item(String chave) {
        return geral.semana.produtos.getOrDefault(chave, geral.mes.produtos.get(chave));
    }

    private void colunasPeriodo(String nome, Function<ResumoFuncionario, Periodo> obter) {
        Function<String, ProdutoVendido> buscar = chave -> obter.apply(geral).produtos.get(chave);
        quantidades(produtos, "Qtd. " + nome, 112, buscar);
        coluna(produtos, "Valor " + nome + " (R$)", 147,
                k -> buscar.apply(k) == null ? 0L : buscar.apply(k).centavos, this::reais);
    }

    private <T> void quantidades(TableView<T> tabela, String titulo, int largura, Function<T, ProdutoVendido> obter) {
        var qtd = coluna(tabela, titulo, largura, obter, null);
        qtd.setComparator(Comparator.comparingLong(p -> p == null ? 0 : p.mil));
        qtd.setCellFactory(c -> new TableCell<T, ProdutoVendido>() {
            @Override protected void updateItem(ProdutoVendido p, boolean vazio) {
                super.updateItem(p, vazio);
                setGraphic(vazio ? null : HistoricoAcertosController.quantidade(
                        Estoque.quantidade(p == null ? 0 : p.mil), p != null && p.arredondado));
            }
        });
    }

    static String cor(long valor) {
        return valor == 0 ? "positivo" : valor < 0 ? "negativo" : "sobra";
    }

    private void diferenca(Label label, String titulo, Periodo periodo) {
        label.setText(titulo + reais(periodo.diferencaCentavos));
        label.getStyleClass().removeAll("positivo", "negativo", "sobra");
        label.getStyleClass().add(cor(periodo.diferencaCentavos));
    }

    private <T> void dinheiro(TableView<T> tabela, String nome, int largura, Function<T,Long> valor, String estilo) {
        TableColumn<T,Long> coluna = coluna(tabela, nome, largura, valor, null);
        coluna.setCellFactory(c -> new TableCell<T,Long>() {
            { getStyleClass().add("numero"); }
            @Override protected void updateItem(Long item, boolean vazio) {
                super.updateItem(item, vazio);
                getStyleClass().removeAll("positivo", "negativo", "sobra");
                if (vazio || item == null || getTableRow() == null || getTableRow().getItem() == null) {
                    setText(null);
                    return;
                }
                setText(reais(item));
                getStyleClass().add(estilo == null ? cor(item) : "liquido".equals(estilo) ? (item < 0 ? "negativo" : "positivo") : estilo);
            }
        });
    }

    private <T,V> TableColumn<T,V> coluna(TableView<T> tabela, String nome, int largura,
                              Function<T,V> valor, Function<V,String> formato) {
        TableColumn<T,V> coluna = new TableColumn<>(nome);
        coluna.setPrefWidth(largura);
        coluna.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(valor.apply(c.getValue())));
        if (formato != null) coluna.setCellFactory(c -> new TableCell<T,V>() {
            { getStyleClass().add("numero"); }
            @Override protected void updateItem(V item, boolean vazio) {
                super.updateItem(item, vazio);
                setText(vazio || item == null || getTableRow() == null || getTableRow().getItem() == null ? null : formato.apply(item));
            }
        });
        tabela.getColumns().add(coluna);
        return coluna;
    }

    private String reais(long valor) {
        BigDecimal quantia = BigDecimal.valueOf(valor, 2);
        String texto = moeda.format(quantia.abs()).replace('\u00a0', ' ');
        return valor < 0 ? texto.replace("R$ ", "R$ -") : texto;
    }

    private String card(Periodo dados) {
        return dados.acertos + (dados.acertos == 1 ? " acerto" : " acertos")
                + "\nTotal recebido na rua: " + reais(dados.recebidoCentavos)
                + "\nVenda de produtos: " + reais(dados.centavos)
                + "\nGastos: " + reais(dados.gastosCentavos)
                + "\nProdutos − Gastos: " + reais(dados.liquidoCentavos);
    }

    @FXML private void hoje() {
        referencia.setValue(LocalDate.now());
    }

    @FXML void atualizar() {
        try {
            atualizando = true;
            var resumo = Estoque.resumoVendas(referencia.getValue());
            dados = resumo;
            String anteriorFiltro = filtro.getValue();
            filtro.getItems().setAll("Todos os funcionários");
            resumo.funcionarios.values().forEach(f -> filtro.getItems().add(f.nome));
            filtro.getSelectionModel().select(Math.max(0, filtro.getItems().indexOf(anteriorFiltro)));
            periodo.getItems().setAll("Semana", "Mês");
            resumo.geral.dias.forEach(d -> periodo.getItems().add(d.rotulo));
            periodo.getSelectionModel().selectFirst();
            intervalo.setText("Semana: " + DATA.format(resumo.segunda) + " a " + DATA.format(resumo.domingo)
                    + "   •   Mês: " + MES.format(resumo.inicioMes));
            var anterior = pessoas.getSelectionModel().getSelectedItem();
            pessoas.getItems().setAll(resumo.funcionarios.values());
            pessoas.sort();
            pessoas.getSelectionModel().selectFirst();
            if (anterior != null) pessoas.getItems().stream().filter(f -> f.nome.equals(anterior.nome))
                    .findFirst().ifPresent(pessoas.getSelectionModel()::select);
            atualizando = false;
            filtrarDias();
            detalhar();

            produtos.getItems().clear();
            geral = resumo.geral;
            semana.setText(card(geral.semana));
            mes.setText(card(geral.mes));
            String rotulo = "Diferença (Rua − [Prod. − Gastos]): ";
            diferenca(difSemana, rotulo, geral.semana);
            diferenca(difMes, rotulo, geral.mes);
            diferenca(rodapeSemana, "Dif. semana: ", geral.semana);
            diferenca(rodapeMes, "Dif. mês: ", geral.mes);
            Set<String> chaves = new LinkedHashSet<>(geral.semana.produtos.keySet());
            chaves.addAll(geral.mes.produtos.keySet());
            produtos.getItems().setAll(chaves);
            produtos.getItems().sort(Comparator.comparingLong(k -> item(k).posicao));
            produtos.sort();
            produtos.refresh();
            totais.setText("Total da semana: " + reais(geral.semana.centavos)
                    + "       Total do mês: " + reais(geral.mes.centavos));
        } catch (SQLException | ArithmeticException ex) {
            dados = null;
            dias.getItems().clear();
            detalhes.getItems().clear();
            for (Label label : List.of(totalDias, liquidoDias, difDias, difSemana, difMes, rodapeSemana, rodapeMes))
                label.setText("—");
            intervalo.setText("Não foi possível consultar este período.");
            pessoas.getItems().clear();
            produtos.getItems().clear();
            semana.setText("—");
            mes.setText("—");
            totais.setText("—");
            TelaInicialController.erro(ex);
        } finally {
            atualizando = false;
        }
    }

    private ResumoFuncionario filtrado() {
        return dados.filtrar(filtro.getSelectionModel().getSelectedIndex() <= 0 ? null : filtro.getValue());
    }

    @FXML private void filtrarDias() {
        if (atualizando || dados == null) return;
        var f = filtrado();
        dias.getSelectionModel().clearSelection();
        dias.getItems().setAll(f.dias);
        var s = f.semana;
        totalDias.setText("Total da semana • " + s.acertos + (s.acertos == 1 ? " acerto" : " acertos")
                + "    Total recebido na rua: " + reais(s.recebidoCentavos)
                + "    Venda de produtos: " + reais(s.centavos) + "    Gastos: " + reais(s.gastosCentavos));
        liquidoDias.setText("Produtos − Gastos: " + reais(s.liquidoCentavos));
        diferenca(difDias, "Diferença (Rua − [Prod. − Gastos]): ", s);
        if (f != dados.geral) pessoas.getSelectionModel().select(f);
        if (periodo.getSelectionModel().getSelectedIndex() >= 2) {
            detalheDoFiltro = true;
            detalhar();
        }
    }

    private void mostrarDia(Periodo dia) {
        detalheDoFiltro = true;
        periodo.getSelectionModel().select(1 + dia.data.getDayOfWeek().getValue());
        detalhar();
    }

    @FXML private void detalhar() {
        if (atualizando || dados == null) return;
        int indice = periodo.getSelectionModel().getSelectedIndex();
        if (indice < 2) detalheDoFiltro = false;
        var pessoa = detalheDoFiltro ? filtrado() : pessoas.getSelectionModel().getSelectedItem();
        detalhes.getItems().clear();
        titulo.setText(pessoa == null ? "Selecione um funcionário" : "Produtos vendidos • "
                + (pessoa == dados.geral ? "Todos os funcionários" : pessoa.nome));
        if (pessoa != null && indice >= 0) {
            Periodo selecao = indice == 0 ? pessoa.semana : indice == 1 ? pessoa.mes : pessoa.dias.get(indice - 2);
            detalhes.getItems().setAll(selecao.produtosOrdenados());
            detalhes.sort();
        }
    }
}
