package com.mycompany.appfilomena.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class GerenciadorBanco {
    private static final String ARQUIVO = System.getProperty("filomena.banco", "filomena.db");
    private static final String URL = "jdbc:sqlite:" + ARQUIVO;

    public static Connection conectar() throws SQLException {
        return DriverManager.getConnection(URL);
    }

    public static void inicializarBanco() {
        String tabelaProdutos = "CREATE TABLE IF NOT EXISTS produtos ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "nome TEXT NOT NULL,"
                + "preco REAL NOT NULL,"
                + "eh_por_peso INTEGER NOT NULL"
                + ");";

        String tabelaVendas = "CREATE TABLE IF NOT EXISTS vendas ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "data TEXT NOT NULL,"
                + "total REAL NOT NULL"
                + ");";

        String tabelaItensVenda = "CREATE TABLE IF NOT EXISTS itens_venda ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "venda_id INTEGER NOT NULL,"
                + "produto_id INTEGER NOT NULL,"
                + "quantidade REAL NOT NULL,"
                + "subtotal REAL NOT NULL,"
                + "FOREIGN KEY (venda_id) REFERENCES vendas(id),"
                + "FOREIGN KEY (produto_id) REFERENCES produtos(id)"
                + ");";
                
        String tabelaEstabelecimentos = "CREATE TABLE IF NOT EXISTS estabelecimentos ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "nome TEXT UNIQUE NOT NULL"
                + ");";

        String tabelaFechamentosBoletos = "CREATE TABLE IF NOT EXISTS fechamentos_boletos ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "data TEXT NOT NULL,"
                + "total_relacao REAL DEFAULT 0,"
                + "deposito REAL DEFAULT 0,"
                + "pix REAL DEFAULT 0,"
                + "cheque REAL DEFAULT 0,"
                + "boletos_credito REAL DEFAULT 0,"
                + "total_creditos REAL DEFAULT 0,"
                + "total_geral REAL NOT NULL"
                + ");";

        String tabelaItensFechamentoBoletos = "CREATE TABLE IF NOT EXISTS itens_fechamento_boletos ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "fechamento_id INTEGER NOT NULL,"
                + "estabelecimento TEXT NOT NULL,"
                + "valor REAL NOT NULL,"
                + "FOREIGN KEY (fechamento_id) REFERENCES fechamentos_boletos(id)"
                + ");";

        try (Connection conn = conectar(); Statement stmt = conn.createStatement()) {
            boolean instalar;
            try (var rs = stmt.executeQuery("SELECT count(*) FROM sqlite_master WHERE type='table' AND name='movimentos'")) {
                instalar = rs.getInt(1) == 0;
            }
            if (instalar && new java.io.File(ARQUIVO).length() > 0) {
                try (var backup = conn.prepareStatement("VACUUM INTO ?")) {
                    backup.setString(1, ARQUIVO + "-antes-estoque-" + java.util.UUID.randomUUID() + ".db");
                    backup.execute();
                }
            }
            conn.setAutoCommit(false);
            stmt.execute(tabelaProdutos);
            stmt.execute(tabelaVendas);
            stmt.execute(tabelaItensVenda);
            stmt.execute(tabelaEstabelecimentos);
            stmt.execute(tabelaFechamentosBoletos);
            stmt.execute(tabelaItensFechamentoBoletos);

            // AUTO-CURA: Injeta as novas colunas à força se a tabela for da versão antiga
            try { stmt.execute("ALTER TABLE fechamentos_boletos ADD COLUMN total_relacao REAL DEFAULT 0"); } catch (Exception e) {}
            try { stmt.execute("ALTER TABLE fechamentos_boletos ADD COLUMN deposito REAL DEFAULT 0"); } catch (Exception e) {}
            try { stmt.execute("ALTER TABLE fechamentos_boletos ADD COLUMN pix REAL DEFAULT 0"); } catch (Exception e) {}
            try { stmt.execute("ALTER TABLE fechamentos_boletos ADD COLUMN cheque REAL DEFAULT 0"); } catch (Exception e) {}
            try { stmt.execute("ALTER TABLE fechamentos_boletos ADD COLUMN boletos_credito REAL DEFAULT 0"); } catch (Exception e) {}
            try { stmt.execute("ALTER TABLE fechamentos_boletos ADD COLUMN total_creditos REAL DEFAULT 0"); } catch (Exception e) {}

            inserirProdutosPadrao(stmt);
            if (instalar) Estoque.instalar(stmt);
            conn.commit();
            
            System.out.println("Banco de dados SQLite inicializado e atualizado com sucesso!");
        } catch (SQLException e) {
            throw new IllegalStateException("Não foi possível preparar o banco: " + e.getMessage(), e);
        }
    }

    private static void inserirProdutosPadrao(Statement stmt) throws SQLException {
        var rs = stmt.executeQuery("SELECT COUNT(*) FROM produtos");
        if (rs.next() && rs.getInt(1) == 0) {
            stmt.execute("INSERT INTO produtos (nome, preco, eh_por_peso) VALUES ('Mussarela Barra', 110.00, 0);");
            stmt.execute("INSERT INTO produtos (nome, preco, eh_por_peso) VALUES ('Mussarela Tubular', 81.00, 0);");
            stmt.execute("INSERT INTO produtos (nome, preco, eh_por_peso) VALUES ('Manteiga Pequena', 47.50, 0);");
            stmt.execute("INSERT INTO produtos (nome, preco, eh_por_peso) VALUES ('Manteiga Grande', 41.00, 0);");
        }
    }
}