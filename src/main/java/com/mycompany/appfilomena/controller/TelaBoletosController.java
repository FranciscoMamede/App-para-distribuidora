package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.GerenciadorBanco;
import java.net.URL;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDateTime;
import javafx.scene.layout.Region;
import javafx.scene.layout.Priority;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.math.BigDecimal;
import java.sql.SQLException;
import com.mycompany.appfilomena.database.Estoque;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

public class TelaBoletosController implements Initializable {

    @FXML private TextField txtEstabelecimento;
    @FXML private TextField txtValorBoleto;
    @FXML private VBox containerBoletos;
    
    @FXML private TextField txtDeposito;
    @FXML private TextField txtPix;
    @FXML private TextField txtCheque;
    @FXML private TextField txtBoletoCredito;
    
    @FXML private Label lblTotalRelacao;
    @FXML private Label lblTotalCreditos;
    @FXML private Label lblTotalGeral;

    private List<BoletoTemporario> listaBoletosDaSessao = new ArrayList<>();
    private List<String> listaNomesCadastrados = new ArrayList<>();
    private DecimalFormat formatadorMoeda;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        configurarFormatador();
        carregarNomesDoBanco();
        configurarAutocomplete();
        configurarAtualizacaoEmTempoReal();
    }

    private void configurarFormatador() {
        DecimalFormatSymbols simbolos = new DecimalFormatSymbols(new Locale("pt", "BR"));
        simbolos.setGroupingSeparator('.');
        simbolos.setDecimalSeparator(',');
        formatadorMoeda = new DecimalFormat("#,##0.00", simbolos);
    }

    private void configurarAtualizacaoEmTempoReal() {
        txtDeposito.textProperty().addListener((obs, old, novo) -> recalcularTotais());
        txtPix.textProperty().addListener((obs, old, novo) -> recalcularTotais());
        txtCheque.textProperty().addListener((obs, old, novo) -> recalcularTotais());
        txtBoletoCredito.textProperty().addListener((obs, old, novo) -> recalcularTotais());
    }

    private long lerValorCampo(TextField campo) {
        String texto = campo.getText();
        return texto == null || texto.isBlank() ? 0L : Estoque.numero(texto, 2);
    }

    private String moeda(long centavos) {
        return "R$ " + formatadorMoeda.format(BigDecimal.valueOf(centavos, 2));
    }

    private long totalRelacao() {
        long total = 0;
        for (BoletoTemporario boleto : listaBoletosDaSessao)
            total = Math.addExact(total, boleto.valorCentavos);
        return total;
    }

    private final class Fechamento {
        final long relacao = totalRelacao();
        final long deposito = lerValorCampo(txtDeposito);
        final long pix = lerValorCampo(txtPix);
        final long cheque = lerValorCampo(txtCheque);
        final long boletos = lerValorCampo(txtBoletoCredito);
        final long creditos = Math.addExact(Math.addExact(deposito, pix), Math.addExact(cheque, boletos));
        final long geral = Math.addExact(relacao, creditos);
    }

    private void recalcularTotais() {
        try {
            lblTotalRelacao.setText(moeda(totalRelacao()));
            Fechamento valores = new Fechamento();
            lblTotalCreditos.setText(moeda(valores.creditos));
            lblTotalGeral.setText(moeda(valores.geral));
        } catch (IllegalArgumentException | ArithmeticException ex) {
            lblTotalCreditos.setText("Revise os valores");
            lblTotalGeral.setText("—");
        }
    }

    private void carregarNomesDoBanco() {
        try (Connection conn = GerenciadorBanco.conectar();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT nome FROM estabelecimentos ORDER BY nome COLLATE NOCASE")) {
            listaNomesCadastrados.clear();
            while (rs.next()) listaNomesCadastrados.add(rs.getString("nome"));
        } catch (SQLException ex) { TelaInicialController.erro(ex); }
    }

    private void configurarAutocomplete() {
        Autocomplete.configurar(txtEstabelecimento, listaNomesCadastrados, nome -> {
            try (Connection conn = GerenciadorBanco.conectar();
                 PreparedStatement ps = conn.prepareStatement("DELETE FROM estabelecimentos WHERE nome = ? COLLATE BINARY")) {
                ps.setString(1, nome);
                ps.executeUpdate();
                listaNomesCadastrados.remove(nome);
            }
        });
    }

    private void salvarNomeSeNovo(String nome) throws SQLException {
        if (listaNomesCadastrados.stream().anyMatch(nome::equalsIgnoreCase)) return;
        try (Connection conn = GerenciadorBanco.conectar();
             PreparedStatement ps = conn.prepareStatement("INSERT INTO estabelecimentos(nome) VALUES(?)")) {
            ps.setString(1, nome);
            ps.executeUpdate();
            listaNomesCadastrados.add(nome);
        }
    }

    private static final class BoletoTemporario {
        final String nome;
        final long valorCentavos;

        BoletoTemporario(String estabelecimento, String valor) {
            nome = estabelecimento.strip();
            if (nome.isEmpty()) throw new IllegalArgumentException("Informe o estabelecimento.");
            valorCentavos = Estoque.numero(valor, 2);
            if (valorCentavos <= 0) throw new IllegalArgumentException("Informe um valor maior que zero.");
        }
    }

    @FXML private void adicionarBoleto(ActionEvent event) {
        try {
            BoletoTemporario boleto = new BoletoTemporario(txtEstabelecimento.getText(), txtValorBoleto.getText());
            Math.addExact(totalRelacao(), boleto.valorCentavos);
            salvarNomeSeNovo(boleto.nome);
            listaBoletosDaSessao.add(boleto);
            renderizarBoletos();
            txtEstabelecimento.clear();
            txtValorBoleto.clear();
            txtEstabelecimento.requestFocus();
        } catch (Exception ex) { TelaInicialController.erro(ex); }
    }

    private void editarBoleto(BoletoTemporario original) {
        Dialog<ButtonType> dialogo = new Dialog<>();
        dialogo.setTitle("Editar boleto");
        TextField nome = new TextField(original.nome);
        TextField valor = new TextField(formatadorMoeda.format(BigDecimal.valueOf(original.valorCentavos, 2)));
        dialogo.getDialogPane().setContent(new VBox(8, new Label("Estabelecimento"), nome, new Label("Valor (R$)"), valor));
        ButtonType salvar = new ButtonType("Salvar", ButtonBar.ButtonData.OK_DONE);
        dialogo.getDialogPane().getButtonTypes().addAll(salvar, ButtonType.CANCEL);
        dialogo.getDialogPane().lookupButton(salvar).addEventFilter(ActionEvent.ACTION, e -> {
            try {
                BoletoTemporario novo = new BoletoTemporario(nome.getText(), valor.getText());
                Math.addExact(totalRelacao() - original.valorCentavos, novo.valorCentavos);
                salvarNomeSeNovo(novo.nome);
                listaBoletosDaSessao.set(listaBoletosDaSessao.indexOf(original), novo);
                renderizarBoletos();
            } catch (Exception ex) {
                e.consume();
                TelaInicialController.erro(ex);
            }
        });
        dialogo.showAndWait();
    }

    private void renderizarBoletos() {
        containerBoletos.getChildren().clear();
        for (BoletoTemporario boleto : listaBoletosDaSessao) {
            Label nome = new Label(boleto.nome);
            nome.setWrapText(true);
            nome.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(nome, javafx.scene.layout.Priority.ALWAYS);
            Label valor = new Label(moeda(boleto.valorCentavos));
            valor.getStyleClass().add("forte");
            Button editar = new Button("Editar");
            Button remover = new Button("Remover");
            editar.setOnAction(e -> editarBoleto(boleto));
            remover.setOnAction(e -> {
                listaBoletosDaSessao.remove(boleto);
                renderizarBoletos();
            });
            HBox linha = new HBox(10, nome, valor, editar, remover);
            linha.setAlignment(Pos.CENTER_LEFT);
            linha.getStyleClass().add("linha-financeira");
            containerBoletos.getChildren().add(linha);
        }
        recalcularTotais();
    }

    @FXML private void salvarFechamentoNoBanco(ActionEvent event) {
        try {
            if (!txtEstabelecimento.getText().isBlank() || !txtValorBoleto.getText().isBlank())
                throw new IllegalArgumentException("Adicione o boleto em preenchimento ou limpe os dois campos.");
            Fechamento valores = new Fechamento();
            if (valores.geral == 0) throw new IllegalArgumentException("Informe um boleto ou crédito.");
            gravar(valores);
        } catch (ArithmeticException ex) {
            TelaInicialController.erro(new IllegalArgumentException("A soma ultrapassa o limite. Revise os valores."));
            return;
        } catch (Exception ex) {
            TelaInicialController.erro(ex);
            return;
        }
        listaBoletosDaSessao.clear();
        txtDeposito.clear();
        txtPix.clear();
        txtCheque.clear();
        txtBoletoCredito.clear();
        renderizarBoletos();
        new Alert(Alert.AlertType.INFORMATION, "Caixa salvo com sucesso!").showAndWait();
    }

    private void gravar(Fechamento valores) throws SQLException {
        String sql = "INSERT INTO fechamentos_boletos(data,total_relacao,deposito,pix,cheque,boletos_credito,"
                + "total_creditos,total_geral,hora) VALUES(?,?,?,?,?,?,?,?,?)";
        try (Connection conn = GerenciadorBanco.conectar()) {
            conn.setAutoCommit(false);
            try (PreparedStatement cabecalho = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
                 PreparedStatement item = conn.prepareStatement(
                         "INSERT INTO itens_fechamento_boletos(fechamento_id,estabelecimento,valor) VALUES(?,?,?)")) {
                LocalDateTime agora = LocalDateTime.now();
                cabecalho.setString(1, agora.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
                cabecalho.setString(9, agora.format(DateTimeFormatter.ofPattern("HH:mm")));
                long[] campos = {valores.relacao, valores.deposito, valores.pix, valores.cheque,
                        valores.boletos, valores.creditos, valores.geral};
                for (int i = 0; i < campos.length; i++) cabecalho.setDouble(i + 2, campos[i] / 100.0);
                cabecalho.executeUpdate();
                try (ResultSet chaves = cabecalho.getGeneratedKeys()) {
                    if (!chaves.next()) throw new SQLException("Não foi possível identificar o fechamento.");
                    item.setLong(1, chaves.getLong(1));
                }
                for (BoletoTemporario boleto : listaBoletosDaSessao) {
                    item.setString(2, boleto.nome);
                    item.setDouble(3, boleto.valorCentavos / 100.0);
                    item.executeUpdate();
                }
                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            }
        }
    }
}

final class Autocomplete {
    private boolean selecionando;

    static void configurar(TextField campo, List<String> nomes) {
        configurar(campo, nomes, null);
    }

    @FunctionalInterface
    interface Exclusao {
        void remover(String nome) throws SQLException;
    }

    static void configurar(TextField campo, List<String> nomes, Exclusao exclusao) {
        new Autocomplete().instalar(campo, nomes, exclusao);
    }

    private void instalar(TextField campo, List<String> nomes, Exclusao exclusao) {
        ContextMenu menu = new ContextMenu();
        campo.textProperty().addListener((obs, anterior, texto) -> {
            if (selecionando) return;
            menu.hide();
            menu.getItems().clear();
            if (texto == null || texto.isBlank() || !campo.isFocused()) return;
            String filtro = texto.strip().toLowerCase(Locale.ROOT);
            for (String nome : nomes) {
                if (nome.equalsIgnoreCase(texto) || !nome.toLowerCase(Locale.ROOT).contains(filtro)) continue;
                MenuItem item = exclusao == null ? new MenuItem(nome) : sugestao(campo, menu, nome, exclusao);
                item.setOnAction(e -> {
                    menu.hide();
                    selecionando = true;
                    try {
                        campo.setText(nome);
                        campo.end();
                    } finally {
                        selecionando = false;
                    }
                });
                menu.getItems().add(item);
            }
            if (!menu.getItems().isEmpty()) menu.show(campo, javafx.geometry.Side.BOTTOM, 0, 0);
        });
    }

    private CustomMenuItem sugestao(TextField campo, ContextMenu menu, String nome, Exclusao exclusao) {
        Label descricao = new Label(nome);
        Region espaco = new Region();
        HBox.setHgrow(espaco, Priority.ALWAYS);
        Button excluir = new Button("×");
        excluir.setTooltip(new Tooltip("Excluir esta sugestão"));
        excluir.getStyleClass().add("remover-sugestao");
        excluir.setFocusTraversable(false);
        excluir.setMinWidth(Region.USE_PREF_SIZE);
        HBox linha = new HBox(6, descricao, espaco, excluir);
        linha.setAlignment(Pos.CENTER_LEFT);
        linha.setPrefWidth(Math.max(220, campo.getWidth() - 44));
        CustomMenuItem item = new CustomMenuItem(linha, false);
        excluir.setOnMouseClicked(event -> event.consume());
        excluir.setOnAction(event -> {
            event.consume();
            try {
                exclusao.remover(nome);
                menu.getItems().remove(item);
                if (menu.getItems().isEmpty()) menu.hide();
                else menu.getScene().getWindow().sizeToScene();
            } catch (SQLException ex) {
                menu.hide();
                TelaInicialController.erro(ex);
            }
        });
        return item;
    }
}
