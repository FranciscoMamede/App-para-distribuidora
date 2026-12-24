package com.mycompany.appfilomena.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class GerenciadorBanco {
    private static final String ARQUIVO = System.getProperty("filomena.banco", "filomena.db");
    private static final String URL = "jdbc:sqlite:" + ARQUIVO;

    public static Connection conectar() throws SQLException {
        Connection conn = DriverManager.getConnection(URL);
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA foreign_keys=ON");
            return conn;
        } catch (SQLException ex) {
            conn.close();
            throw ex;
        }
    }

    private static boolean faltaColuna(Connection c, String tabela, String coluna) throws SQLException {
        try (var p = c.prepareStatement("SELECT 1 FROM pragma_table_info(?) WHERE name=? COLLATE NOCASE")) {
            p.setString(1, tabela);
            p.setString(2, coluna);
            try (var r = p.executeQuery()) { return !r.next(); }
        }
    }

    private static boolean pendente(Connection c, String chave) throws SQLException {
        if (faltaColuna(c, "migracoes", "chave")) return true;
        try (var p = c.prepareStatement("SELECT 1 FROM migracoes WHERE chave=?")) {
            p.setString(1, chave);
            try (var r = p.executeQuery()) { return !r.next(); }
        }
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
                + "hora TEXT, total_relacao REAL DEFAULT 0,"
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
            boolean migrar;
            try (var rs = stmt.executeQuery("SELECT COUNT(*) FROM pragma_table_info('produtos') WHERE name='categoria'")) {
                migrar = rs.getInt(1) == 0;
            }
            boolean criarAcertos;
            try (var rs = stmt.executeQuery("SELECT count(*) FROM sqlite_master WHERE type='table' "
                    + "AND name IN ('acertos_funcionario','gastos_acerto')")) {
                criarAcertos = rs.getInt(1) < 2;
            }
            boolean hora = faltaColuna(conn, "fechamentos_boletos", "hora");
            boolean bonus = faltaColuna(conn, "movimentos", "bonificacao_mil");
            boolean categoria = faltaColuna(conn, "movimentos", "categoria_compra");
            boolean ordem = faltaColuna(conn, "produtos", "ordem");
            boolean aplicarCatalogo = faltaColuna(conn, "migracoes", "chave");
            if (!aplicarCatalogo) {
                try (var rs = stmt.executeQuery("SELECT 1 FROM migracoes WHERE chave='catalogo_precos_ordem_v1'")) {
                    aplicarCatalogo = !rs.next();
                }
            }
            boolean adicionarFator = faltaColuna(conn, "produtos", "unidades_por_preco");
            boolean migrarManteigas = faltaColuna(conn, "migracoes", "chave");
            if (!migrarManteigas) {
                try (var rs = stmt.executeQuery("SELECT 1 FROM migracoes WHERE chave='manteigas_preco_kg_v1'")) {
                    migrarManteigas = !rs.next();
                }
            }
            boolean estoqueReal = faltaColuna(conn, "produtos", "estoque_real_mil");
            boolean arredondado = faltaColuna(conn, "movimentos", "arredondado");
            boolean valor = faltaColuna(conn, "movimentos", "valor_centavos");
            boolean horaAcerto = faltaColuna(conn, "acertos_funcionario", "hora");
            boolean saldos = pendente(conn, "saldos_inteiros_v1");
            boolean formula = pendente(conn, "acertos_formula_v1");
            if ((estoqueReal || arredondado || valor || horaAcerto || saldos || formula || adicionarFator || migrarManteigas || instalar || migrar || criarAcertos || hora || bonus || categoria || ordem || aplicarCatalogo) && new java.io.File(ARQUIVO).length() > 0) {
                try (var backup = conn.prepareStatement("VACUUM INTO ?")) {
                    backup.setString(1, ARQUIVO + "-antes-estoque-" + java.util.UUID.randomUUID() + ".db");
                    backup.execute();
                }
            }
            conn.setAutoCommit(false);
            stmt.execute(tabelaProdutos);
            if (estoqueReal) stmt.execute("ALTER TABLE produtos ADD COLUMN estoque_real_mil INTEGER NOT NULL DEFAULT 0 "
                    + "CHECK(estoque_real_mil >= 0 AND estoque_real_mil % 1000 = 0)");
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


            if (hora && faltaColuna(conn, "fechamentos_boletos", "hora"))
                stmt.execute("ALTER TABLE fechamentos_boletos ADD COLUMN hora TEXT");
            if (instalar) Estoque.instalar(stmt);
            if (bonus) stmt.execute("ALTER TABLE movimentos ADD COLUMN bonificacao_mil INTEGER NOT NULL DEFAULT 0");
            if (categoria) stmt.execute("ALTER TABLE movimentos ADD COLUMN categoria_compra TEXT");
            if (migrar) Estoque.migrarCatalogo(conn);
            if (ordem) stmt.execute("ALTER TABLE produtos ADD COLUMN ordem INTEGER NOT NULL DEFAULT 9999");
            if (aplicarCatalogo) {
                stmt.execute("CREATE TABLE IF NOT EXISTS migracoes (chave TEXT PRIMARY KEY)");
                Estoque.precosIniciais(conn);
                stmt.execute("INSERT INTO migracoes(chave) VALUES('catalogo_precos_ordem_v1')");
            }
            if (adicionarFator) stmt.execute("ALTER TABLE produtos ADD COLUMN unidades_por_preco "
                    + "INTEGER NOT NULL DEFAULT 1 CHECK(unidades_por_preco >= 1)");
            if (migrarManteigas) {
                Estoque.migrarManteigas(conn);
                stmt.execute("INSERT INTO migracoes(chave) VALUES('manteigas_preco_kg_v1')");
            }
            stmt.execute("CREATE TABLE IF NOT EXISTS acertos_funcionario ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, operacao_id TEXT UNIQUE NOT NULL REFERENCES operacoes(id),"
                    + "dinheiro_centavos INTEGER NOT NULL, pix_centavos INTEGER NOT NULL, moeda_centavos INTEGER NOT NULL,"
                    + "cheque_centavos INTEGER NOT NULL, notinha_centavos INTEGER NOT NULL, total_recebido_centavos INTEGER NOT NULL,"
                    + "total_gastos_centavos INTEGER NOT NULL, saldo_liquido_centavos INTEGER NOT NULL,"
                    + "total_produtos_centavos INTEGER NOT NULL, diferenca_centavos INTEGER NOT NULL)");
            stmt.execute("CREATE TABLE IF NOT EXISTS gastos_acerto (id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "acerto_id INTEGER NOT NULL REFERENCES acertos_funcionario(id), motivo TEXT NOT NULL,"
                    + "valor_centavos INTEGER NOT NULL CHECK(valor_centavos > 0))");
            if (arredondado) stmt.execute("ALTER TABLE movimentos ADD COLUMN arredondado INTEGER NOT NULL DEFAULT 0");
            if (valor) stmt.execute("ALTER TABLE movimentos ADD COLUMN valor_centavos INTEGER");
            if (horaAcerto) stmt.execute("ALTER TABLE acertos_funcionario ADD COLUMN hora TEXT");
            Estoque.instalarRazaoVendas(stmt);
            if (saldos) {
                Estoque.inteirarSaldos(conn);
                stmt.execute("INSERT INTO migracoes(chave) VALUES('saldos_inteiros_v1')");
            }
            if (formula) {
                stmt.executeUpdate("UPDATE acertos_funcionario SET saldo_liquido_centavos=total_produtos_centavos-total_gastos_centavos,"
                        + "diferenca_centavos=total_recebido_centavos-(total_produtos_centavos-total_gastos_centavos)");
                stmt.execute("INSERT INTO migracoes(chave) VALUES('acertos_formula_v1')");
            }
            conn.commit();
            
            System.out.println("Banco de dados SQLite inicializado e atualizado com sucesso!");
        } catch (SQLException e) {
            throw new IllegalStateException("Não foi possível preparar o banco: " + e.getMessage(), e);
        }
    }
}
