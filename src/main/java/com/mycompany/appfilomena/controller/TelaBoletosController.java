package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.GerenciadorBanco;
import java.net.URL;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.stream.Collectors;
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

    private double somaRelacao = 0.0;
    private List<BoletoTemporario> listaBoletosDaSessao = new ArrayList<>();
    private List<String> listaNomesCadastrados = new ArrayList<>();
    private ContextMenu menuAutocomplete = new ContextMenu();
    private DecimalFormat formatadorMoeda;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        GerenciadorBanco.inicializarBanco(); // FORÇA A ATUALIZAÇÃO DO BANCO AO ABRIR A TELA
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

    private double lerValorCampo(TextField campo) {
        String texto = campo.getText();
        if (texto == null || texto.trim().isEmpty()) return 0.0;
        try {
            String limpo = texto.trim().replace(".", "").replace(",", ".");
            return Double.parseDouble(limpo);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    private void recalcularTotais() {
        double vDeposito = lerValorCampo(txtDeposito);
        double vPix = lerValorCampo(txtPix);
        double vCheque = lerValorCampo(txtCheque);
        double vBoleto = lerValorCampo(txtBoletoCredito);

        double somaCreditos = vDeposito + vPix + vCheque + vBoleto;
        double totalGeral = somaRelacao + somaCreditos;

        lblTotalRelacao.setText("R$ " + formatadorMoeda.format(somaRelacao));
        lblTotalCreditos.setText("R$ " + formatadorMoeda.format(somaCreditos));
        lblTotalGeral.setText("R$ " + formatadorMoeda.format(totalGeral));
    }

    @FXML
    private void voltarParaMenu(ActionEvent event) {
        TelaInicialController.carregarPagina("DashboardCards");
    }

    private void carregarNomesDoBanco() {
        listaNomesCadastrados.clear();
        try (Connection conn = GerenciadorBanco.conectar();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT nome FROM estabelecimentos")) {
            while (rs.next()) { listaNomesCadastrados.add(rs.getString("nome")); }
        } catch (Exception e) {}
    }

    private void configurarAutocomplete() {
        txtEstabelecimento.textProperty().addListener((obs, antigo, novo) -> {
            menuAutocomplete.getItems().clear();
            if (novo.trim().isEmpty()) { menuAutocomplete.hide(); return; }
            
            List<String> filtrados = listaNomesCadastrados.stream()
                    .filter(n -> n.toLowerCase().contains(novo.toLowerCase()))
                    .collect(Collectors.toList());

            if (filtrados.isEmpty()) { menuAutocomplete.hide(); } else {
                for (String nome : filtrados) {
                    MenuItem item = new MenuItem(nome);
                    item.setOnAction(e -> {
                        txtEstabelecimento.setText(nome);
                        txtEstabelecimento.positionCaret(nome.length());
                    });
                    menuAutocomplete.getItems().add(item);
                }
                menuAutocomplete.show(txtEstabelecimento, javafx.geometry.Side.BOTTOM, 0, 0);
            }
        });
    }

    @FXML
    private void adicionarBoleto(ActionEvent event) {
        String nome = txtEstabelecimento.getText().trim();
        String valorTxt = txtValorBoleto.getText().trim().replace(".", "").replace(",", ".");

        if (nome.isEmpty() || valorTxt.isEmpty()) return;

        try {
            double valor = Double.parseDouble(valorTxt);
            listaBoletosDaSessao.add(new BoletoTemporario(nome, valor));

            HBox linha = new HBox();
            linha.setAlignment(Pos.CENTER_LEFT);
            linha.setStyle("-fx-border-color: #e2e8f0; -fx-border-width: 0 0 1 0; -fx-padding: 8 0;");

            Label lblNome = new Label(nome.toUpperCase());
            lblNome.setPrefWidth(400);
            
            Label lblVal = new Label("R$ " + formatadorMoeda.format(valor));
            lblVal.setPrefWidth(150);
            lblVal.setStyle("-fx-font-weight: bold;");

            linha.getChildren().addAll(lblNome, lblVal);
            containerBoletos.getChildren().add(linha);

            somaRelacao += valor;
            recalcularTotais();

            salvarNomeSeNovo(nome);
            txtEstabelecimento.clear();
            txtValorBoleto.clear();
            txtEstabelecimento.requestFocus();
        } catch (Exception e) { e.printStackTrace(); }
    }

    private void salvarNomeSeNovo(String nome) {
        if (listaNomesCadastrados.stream().anyMatch(n -> n.equalsIgnoreCase(nome))) return;
        try (Connection conn = GerenciadorBanco.conectar(); PreparedStatement ps = conn.prepareStatement("INSERT INTO estabelecimentos (nome) VALUES (?)")) {
            ps.setString(1, nome); ps.executeUpdate();
            listaNomesCadastrados.add(nome);
        } catch (Exception e) {}
    }

    @FXML
    private void salvarFechamentoNoBanco(ActionEvent event) {
        if (listaBoletosDaSessao.isEmpty() && lerValorCampo(txtDeposito) == 0 && lerValorCampo(txtPix) == 0 && lerValorCampo(txtCheque) == 0 && lerValorCampo(txtBoletoCredito) == 0) {
            mostrarMensagem("Aviso", "A relação e os créditos estão vazios!");
            return;
        }

        String dataHoje = LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        
        double vDep = lerValorCampo(txtDeposito);
        double vPix = lerValorCampo(txtPix);
        double vCheq = lerValorCampo(txtCheque);
        double vBolCred = lerValorCampo(txtBoletoCredito);
        double tCreditos = vDep + vPix + vCheq + vBolCred;
        double tGeral = somaRelacao + tCreditos;

        String sqlCabecalho = "INSERT INTO fechamentos_boletos (data, total_relacao, deposito, pix, cheque, boletos_credito, total_creditos, total_geral) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        String sqlItens = "INSERT INTO itens_fechamento_boletos (fechamento_id, estabelecimento, valor) VALUES (?, ?, ?)";

        try (Connection conn = GerenciadorBanco.conectar()) {
            conn.setAutoCommit(false);

            try (PreparedStatement psCabecalho = conn.prepareStatement(sqlCabecalho, Statement.RETURN_GENERATED_KEYS)) {
                psCabecalho.setString(1, dataHoje);
                psCabecalho.setDouble(2, somaRelacao);
                psCabecalho.setDouble(3, vDep);
                psCabecalho.setDouble(4, vPix);
                psCabecalho.setDouble(5, vCheq);
                psCabecalho.setDouble(6, vBolCred);
                psCabecalho.setDouble(7, tCreditos);
                psCabecalho.setDouble(8, tGeral);
                psCabecalho.executeUpdate();

                ResultSet rs = psCabecalho.getGeneratedKeys();
                if (rs.next()) {
                    int fechamentoId = rs.getInt(1);
                    if (!listaBoletosDaSessao.isEmpty()) {
                        try (PreparedStatement psItem = conn.prepareStatement(sqlItens)) {
                            for (BoletoTemporario b : listaBoletosDaSessao) {
                                psItem.setInt(1, fechamentoId);
                                psItem.setString(2, b.getNome());
                                psItem.setDouble(3, b.getValor());
                                psItem.addBatch();
                            }
                            psItem.executeBatch();
                        }
                    }
                }
                conn.commit();
                mostrarMensagem("Sucesso", "Caixa salvo com sucesso!");
                
                containerBoletos.getChildren().clear();
                listaBoletosDaSessao.clear();
                txtDeposito.clear(); txtPix.clear(); txtCheque.clear(); txtBoletoCredito.clear();
                somaRelacao = 0.0;
                recalcularTotais();
                
            } catch (Exception ex) {
                conn.rollback();
                // AQUI A MÁGICA DO ERRO: Ele vai imprimir o defeito exato no painel!
                mostrarMensagem("Erro SQL", "Falha: " + ex.getMessage());
                ex.printStackTrace();
            }
        } catch (Exception e) { 
            e.printStackTrace(); 
        }
    }

    private void mostrarMensagem(String tit, String msg) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(tit); alert.setHeaderText(null); alert.setContentText(msg); alert.showAndWait();
    }

    private static class BoletoTemporario {
        private String nome; private double valor;
        public BoletoTemporario(String n, double v) { this.nome = n; this.valor = v; }
        public String getNome() { return nome; }
        public double getValor() { return valor; }
    }
}