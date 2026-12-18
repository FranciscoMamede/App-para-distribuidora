package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.GerenciadorBanco;
import java.net.URL;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.ResourceBundle;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

public class TelaHistoricoBoletosController implements Initializable {

    @FXML private ListView<String> listViewFechamentos;
    @FXML private VBox containerDetalhes;
    @FXML private VBox containerCreditos; // Novo container mapeado
    
    @FXML private Label lblResumoRelacao;
    @FXML private Label lblResumoCreditos;
    @FXML private Label lblResumoGeral;

    private DecimalFormat formatadorMoeda;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        configurarFormatador();
        carregarHistoricoCabecalho();

        listViewFechamentos.getSelectionModel().selectedItemProperty().addListener((obs, antigo, novo) -> {
            if (novo != null) {
                try {
                    int id = Integer.parseInt(novo.split(" - ID: ")[1]);
                    carregarDetalhesDoFechamento(id);
                    puxarValoresResumoDoBanco(id);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        });
    }

    private void configurarFormatador() {
        DecimalFormatSymbols simbolos = new DecimalFormatSymbols(new Locale("pt", "BR"));
        simbolos.setGroupingSeparator('.');
        simbolos.setDecimalSeparator(',');
        formatadorMoeda = new DecimalFormat("#,##0.00", simbolos);
    }

    @FXML
    private void voltarParaMenu(ActionEvent event) {
        TelaInicialController.carregarPagina("DashboardCards");
    }

    private void carregarHistoricoCabecalho() {
        listViewFechamentos.getItems().clear();
        String sql = "SELECT id, data, total_geral FROM fechamentos_boletos ORDER BY id DESC";
        try (Connection conn = GerenciadorBanco.conectar();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                String dataDoBanco = rs.getString("data");
                double totalGeral = rs.getDouble("total_geral");
                int id = rs.getInt("id");
                
                String linha = dataDoBanco + " | Total: R$ " + formatadorMoeda.format(totalGeral) + " - ID: " + id;
                listViewFechamentos.getItems().add(linha);
            }
        } catch (Exception e) { 
            e.printStackTrace(); 
        }
    }

    private void carregarDetalhesDoFechamento(int id) {
        containerDetalhes.getChildren().clear();
        String sql = "SELECT estabelecimento, valor FROM itens_fechamento_boletos WHERE fechamento_id = ?";
        try (Connection conn = GerenciadorBanco.conectar();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                boolean temItens = false;
                while (rs.next()) {
                    adicionarLinhaVisual(containerDetalhes, rs.getString("estabelecimento").toUpperCase(), rs.getDouble("valor"), false);
                    temItens = true;
                }
                if (!temItens) exibirMensagemVazia(containerDetalhes, "Nenhum estabelecimento registrado.");
            }
        } catch (Exception e) { e.printStackTrace(); }
    }

    private void puxarValoresResumoDoBanco(int id) {
        containerCreditos.getChildren().clear();
        // A consulta agora puxa os detalhes individuais de créditos também
        String sql = "SELECT total_relacao, total_creditos, total_geral, deposito, pix, cheque, boletos_credito FROM fechamentos_boletos WHERE id = ?";
        
        try (Connection conn = GerenciadorBanco.conectar();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    // Preenche os blocos de resumo do topo
                    lblResumoRelacao.setText("R$ " + formatadorMoeda.format(rs.getDouble("total_relacao")));
                    lblResumoCreditos.setText("R$ " + formatadorMoeda.format(rs.getDouble("total_creditos")));
                    lblResumoGeral.setText("R$ " + formatadorMoeda.format(rs.getDouble("total_geral")));
                    
                    // Desenha o detalhamento individual de cada crédito na tela (só mostra se for maior que zero)
                    double dep = rs.getDouble("deposito");
                    double pix = rs.getDouble("pix");
                    double cheq = rs.getDouble("cheque");
                    double bol = rs.getDouble("boletos_credito");
                    
                    if (dep > 0) adicionarLinhaVisual(containerCreditos, "DEPÓSITO", dep, true);
                    if (pix > 0) adicionarLinhaVisual(containerCreditos, "PIX", pix, true);
                    if (cheq > 0) adicionarLinhaVisual(containerCreditos, "CHEQUE", cheq, true);
                    if (bol > 0) adicionarLinhaVisual(containerCreditos, "BOLETOS DE CRÉDITO", bol, true);
                    
                    if (dep == 0 && pix == 0 && cheq == 0 && bol == 0) {
                        exibirMensagemVazia(containerCreditos, "Nenhum crédito lançado neste fechamento.");
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // Função padronizada para desenhar as linhas bonitas de valores
    private void adicionarLinhaVisual(VBox container, String descricao, double valor, boolean isCredito) {
        HBox linha = new HBox();
        linha.setAlignment(Pos.CENTER_LEFT);
        linha.setStyle("-fx-border-color: #f1f5f9; -fx-border-width: 0 0 1 0; -fx-padding: 6 0;");

        Label lblDesc = new Label(descricao);
        lblDesc.setPrefWidth(350);

        Label lblVal = new Label("R$ " + formatadorMoeda.format(valor));
        if (isCredito) {
            lblVal.setStyle("-fx-font-weight: bold; -fx-text-fill: #16a34a;"); // Verde para créditos
        } else {
            lblVal.setStyle("-fx-font-weight: bold; -fx-text-fill: #0f172a;"); // Preto padrão para relações
        }

        linha.getChildren().addAll(lblDesc, lblVal);
        container.getChildren().add(linha);
    }
    
    // Mostra texto vazio elegante
    private void exibirMensagemVazia(VBox container, String mensagem) {
        Label lblVazio = new Label(mensagem);
        lblVazio.setStyle("-fx-text-fill: #94a3b8; -fx-font-style: italic; -fx-padding: 5 0;");
        container.getChildren().add(lblVazio);
    }
}