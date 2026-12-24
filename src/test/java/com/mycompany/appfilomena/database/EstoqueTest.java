package com.mycompany.appfilomena.database;

import com.mycompany.appfilomena.model.Produto;
import java.nio.file.*;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import static com.mycompany.appfilomena.database.Estoque.*;

public class EstoqueTest {
    private static Path banco;

    @BeforeClass public static void preparar() throws Exception {
        banco = Files.createTempDirectory("filomena-test").resolve("teste.db");
        System.setProperty("filomena.banco", banco.toString());
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + banco);
             Statement s = c.createStatement()) {
            s.execute("CREATE TABLE produtos(id INTEGER PRIMARY KEY, nome TEXT, preco REAL, eh_por_peso INTEGER)");
            s.execute("INSERT INTO produtos VALUES(91,'Leite',3,0),(92,'Queijo',50,1),(93,'  BEBIDA   LACTEA Filomena Mor 1000 g ',3.90,0)");
            s.execute("CREATE TABLE fechamentos_boletos(id INTEGER PRIMARY KEY, data TEXT, total_geral REAL)");
            s.execute("INSERT INTO fechamentos_boletos VALUES(1,'20/05/2026',123.45)");
        }
        GerenciadorBanco.inicializarBanco();
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement()) {
            assertEquals(banco.toRealPath(), Path.of(s.executeQuery("PRAGMA database_list").getString("file")).toRealPath());
        }
    }

    private Produto produto(int id) throws SQLException {
        return produtos().stream().filter(p -> p.getId()==id).findFirst().orElseThrow();
    }

    @Test public void compraVendaEstorno() throws Exception {
        LocalDate hoje=LocalDate.now();
        long[] antes=indicadores(hoje);
        salvar(produto(91),"Leite","unidade",300,0,"Leite",450,null);
        salvar(produto(92),"Queijo","kg",5000,0,"Outros",4000,null);
        var itens=List.of(new Item(produto(91),50000,300));
        registrar("compra",null,itens,"");
        assertThrows(SQLException.class,()->registrar("compra",null,itens,""));
        var saidas=List.of(new Item(produto(91),8000,450));
        registrar("venda","Ana",saidas,"");
        cadastrar("  ANA ");
        assertEquals(1, funcionarios().stream().filter("Ana"::equalsIgnoreCase).count());
        assertThrows(SQLException.class,()->registrar("venda","Ana",saidas,""));
        GerenciadorBanco.inicializarBanco();
        assertEquals(42000,produto(91).getSaldo());
        assertEquals(antes[0]+3600,indicadores(hoje)[0]);
        assertEquals(antes[2]+15000,indicadores(hoje)[2]);
        assertThrows(SQLException.class,()->estornar("compra"));
        assertThrows(SQLException.class,()->registrar("excesso","Bia",List.of(
                new Item(produto(91),1000,300),new Item(produto(92),1000,4000)),""));
        assertEquals(42000,produto(91).getSaldo());
        assertEquals(antes[2]+15000,indicadores(hoje)[2]);
        assertFalse(funcionarios().contains("Bia"));
        estornar("venda");
        assertEquals(antes[0],indicadores(hoje)[0]);
        assertThrows(SQLException.class,()->estornar("venda"));
        estornar("compra");
        assertEquals(0,produto(91).getSaldo());
        try (Connection c=GerenciadorBanco.conectar(); Statement s=c.createStatement()) {
            assertEquals(4,s.executeQuery("SELECT count(*) FROM movimentos WHERE produto=91").getInt(1));
        }
    }

    @Test public void comprasDoMesSeguemDataOriginalECorrecoes() throws Exception {
        LocalDate hoje = LocalDate.of(2024, 3, 15);
        salvar(null, "Teste mensal", "kg", 125, 0);
        Produto p = produtos().stream().filter(x -> x.getNome().equals("Teste mensal")).findFirst().orElseThrow();
        try (Connection c = GerenciadorBanco.conectar(); PreparedStatement data = c.prepareStatement(
                "UPDATE operacoes SET data=? WHERE id=?")) {
            for (LocalDate dia : List.of(hoje.withDayOfMonth(1).minusDays(1), hoje.withDayOfMonth(1),
                    hoje, hoje.plusDays(1))) {
                registrar(dia.toString(), null, List.of(new Item(p, 2000, 125)), "");
                data.setString(1, dia.atTime(23, 59).toString());
                data.setString(2, dia.toString());
                data.executeUpdate();
            }
        }
        assertEquals(500, indicadores(hoje)[2]);
        corrigir("2024-03-01", p.getId(), "3");
        assertEquals(625, indicadores(hoje)[2]);
        corrigir("2024-03-01", p.getId(), "1");
        assertEquals(375, indicadores(hoje)[2]);
        estornar("2024-03-01");
        assertEquals(250, indicadores(hoje)[2]);
        estornar(hoje.toString());
        assertEquals(0, indicadores(hoje)[2]);
    }

    @Test public void cadastroEAjuste() throws Exception {
        assertEquals("kg",produto(92).getUnidade());
        assertThrows(IllegalArgumentException.class, () -> salvar(null,"Nata","kg",1800,125));
        assertThrows(IllegalArgumentException.class, () -> salvar(null,"Nata","kg",1800,0,"Outros",0,500L));
        salvar(null,"Nata","kg",1800,1000);
        Produto p=produtos().stream().filter(x->x.getNome().equals("Nata")).findFirst().orElseThrow();
        assertEquals(1000,p.getSaldo());
        salvar(p,"Nata fresca","kg",1900,0);
        assertEquals("Nata fresca",produto(p.getId()).getNome());
        assertThrows(SQLException.class,()->excluir(p));
        ajustar(p,0,"Contagem");
        assertThrows(SQLException.class,()->ajustar(p,3000,"Ajuste desatualizado"));
        excluir(produto(p.getId()));
        assertFalse(produtos().stream().anyMatch(x->x.getId()==p.getId()));
        assertThrows(IllegalArgumentException.class,()->numero("-2",3));
        assertEquals(238,subtotal(125,1900));
    }

    @Test public void viradaDeMes() throws Exception {
        try (Connection c=GerenciadorBanco.conectar(); Statement s=c.createStatement()) {
            s.execute("INSERT INTO vendas(data,total) VALUES ('2025-03-30',100),('2025-03-31',10),"
                    +"('2025-04-01',2.10),('2025-04-02T23:59:59',3.05),('2025-04-03',50)");
            long[] r=indicadores(LocalDate.of(2025,4,2));
            assertEquals(305,r[0]);
            assertEquals(1515,r[1]);
            assertEquals(515,r[3]);
            s.execute("DELETE FROM vendas WHERE data LIKE '2025-%'");
        }
    }

    @Test public void conferenciaPorProduto() throws Exception {
        assertEquals(6000,converter(12000,2000,"pote","500 g"));
        assertEquals(8000,converter(8000,1000,"pote","200 g"));
        assertEquals(1000, converter(250,2000,"kg","Queijo"));
        assertEquals(1000, converter(200,400,"litro","Leite"));
        assertEquals(7000, converter(12300,2000,"pote","500 g"));
        assertEquals(1000, converter(100,300,"kg","Queijo"));
        assertThrows(IllegalArgumentException.class,()->converter(100,0,"pote","200 g"));
    }

    @Test public void correcoesMantemHistorico() throws Exception {
        salvar(null,"Teste de edição","pote",500,0,"Outros",1000,1000L);
        Produto p=produtos().stream().filter(x->x.getNome().equals("Teste de edição")).findFirst().orElseThrow();
        int id=p.getId();
        registrar("pedido",null,List.of(new Item(p,10000,500)),"");
        corrigir("pedido",id,"15");
        corrigir("pedido",id,"15");
        assertEquals(15000,produto(id).getSaldo());
        long antes=indicadores(LocalDate.now())[0];
        registrar("acerto","Ana Teste",List.of(new Item(p,8000,1000)),"");
        salvar(p,p.getNome(),"pote",500,0,"Outros",1200,null);
        corrigir("acerto",id,"60");
        corrigir("acerto",id,"60");
        assertEquals(9000,produto(id).getSaldo());
        assertEquals(antes+6000,indicadores(LocalDate.now())[0]);
        assertThrows(SQLException.class,()->corrigir("pedido",id,"1"));
        estornar("acerto");
        assertEquals(15000,produto(id).getSaldo());
        estornar("pedido");
        assertEquals(0,produto(id).getSaldo());
        assertThrows(SQLException.class,()->corrigir("acerto",id,"30"));
        try (Connection c=GerenciadorBanco.conectar(); Statement s=c.createStatement()) {
            assertEquals(6,s.executeQuery("SELECT count(*) FROM movimentos WHERE produto="+id).getInt(1));
        }
    }

    @Test public void formatosBrasileiros() {
        assertEquals(1200000L, numero("1.200", 3));
        assertEquals(120000L, numero("1.200", 2));
        assertEquals(120050L, numero("1.200,50", 2));
        assertEquals(1200125L, numero("1.200,125", 3));
        assertEquals(125L, numero("0,125", 3));
        assertEquals(Long.MAX_VALUE, numero("92233720368547758,07", 2));
        for (String texto : new String[]{null, "", "  ", "1.25", "1.2345", "-2", "0,123",
                "92233720368547758,08", "999999999999999999999999"}) {
            assertThrows(IllegalArgumentException.class, () -> numero(texto, 2));
        }
    }

    @Test public void acertoAtomico() throws Exception {
        salvar(null, "Produto de caixa", "pote", 100, 3000, "Outros", 505, null);
        Produto p = produtos().stream().filter(x -> x.getNome().equals("Produto de caixa")).findFirst().orElseThrow();
        DadosAcerto dados = new DadosAcerto(500, 300, 25, 150, 75,
                List.of(new GastoAcerto("Rota", 50), new GastoAcerto("Pedágio", 15)));
        Item primeiro = new Item(p, 2000, 505);
        registrar("caixa", "Carlos", List.of(primeiro), "Resumo", dados);
        GerenciadorBanco.inicializarBanco();
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement()) {
            try (ResultSet r = s.executeQuery("SELECT * FROM acertos_funcionario WHERE operacao_id='caixa'")) {
                assertTrue(r.next());
                assertEquals(500, r.getLong("dinheiro_centavos"));
                assertEquals(300, r.getLong("pix_centavos"));
                assertEquals(25, r.getLong("moeda_centavos"));
                assertEquals(150, r.getLong("cheque_centavos"));
                assertEquals(75, r.getLong("notinha_centavos"));
                assertEquals(1050, r.getLong("total_recebido_centavos"));
                assertEquals(65, r.getLong("total_gastos_centavos"));
                assertEquals(945, r.getLong("saldo_liquido_centavos"));
                assertEquals(1010, r.getLong("total_produtos_centavos"));
                assertEquals(105, r.getLong("diferenca_centavos"));
            }
            try (ResultSet r = s.executeQuery("SELECT motivo,valor_centavos FROM gastos_acerto g JOIN acertos_funcionario a "
                    + "ON a.id=g.acerto_id WHERE operacao_id='caixa' ORDER BY g.id")) {
                assertTrue(r.next());
                assertEquals("Rota", r.getString(1));
                assertEquals(50, r.getLong(2));
                assertTrue(r.next());
                assertEquals("Pedágio", r.getString(1));
                assertEquals(15, r.getLong(2));
                assertFalse(r.next());
            }
            salvar(null, "Sem saldo", "pote", 100, 0, "Outros", 505, null);
            Produto vazio = produtos().stream().filter(x -> x.getNome().equals("Sem saldo")).findFirst().orElseThrow();
            List<String> tabelas = List.of("operacoes", "funcionarios", "vendas", "itens_venda", "movimentos",
                    "acertos_funcionario", "gastos_acerto");
            Map<String,Integer> antes = new HashMap<>();
            for (String tabela : tabelas) antes.put(tabela, contar(s, tabela));
            SQLException erro = assertThrows(SQLException.class, () -> registrar("falha", "Teste rollback",
                    List.of(new Item(p,1000,505), new Item(vazio,1000,505)), "", dados));
            assertTrue(erro.getMessage().contains("insuficiente"));
            for (String tabela : tabelas) assertEquals(tabela, antes.get(tabela).intValue(), contar(s,tabela));
            assertEquals(1000, produto(p.getId()).getSaldo());
            assertTrue(funcionarios().contains("Carlos"));
        }
    }

    private int contar(Statement s, String tabela) throws SQLException {
        try (ResultSet r = s.executeQuery("SELECT count(*) FROM " + tabela)) {
            return r.getInt(1);
        }
    }

    @Test public void quantidadesNegativas() {
        assertEquals("-10", quantidade(-10000));
        assertEquals("-1,25", quantidade(-1250));
    }

    private Produto novo(String nome, String unidade, long preco) throws SQLException {
        salvar(null, nome, unidade, 100, 50000, "Outros", preco, null);
        return produtos().stream().filter(p -> nome.equals(p.getNome())).findFirst().orElseThrow();
    }

    private void vendaEm(String id, String pessoa, String dia, Item... itens) throws SQLException {
        registrar(id, pessoa, List.of(itens), "");
        try (Connection c = GerenciadorBanco.conectar();
             PreparedStatement p = c.prepareStatement("UPDATE operacoes SET data=? WHERE id=?")) {
            p.setString(1, dia + "T23:59:59");
            p.setString(2, id);
            assertEquals(1, p.executeUpdate());
        }
    }

    private ResumoFuncionario pessoa(ResumoVendas resumo, String nome) {
        return resumo.funcionarios.values().stream().filter(f -> f.nome.equals(nome)).findFirst().orElseThrow();
    }

    @Test public void semanaEntreDoisMeses() throws Exception {
        var item = new Item(novo("Creme", "kg", 101), 1000, 101);
        cadastrar("Sem vendas");
        vendaEm("domingo", "Lucia", "2024-01-28", item);
        vendaEm("segunda", "Lucia", "2024-01-29", item);
        vendaEm("quinta", "Luiz", "2024-02-01", item);
        vendaEm("fimSemana", "Luiz", "2024-02-04", item);
        vendaEm("proxima", "Luiz", "2024-02-05", item);
        vendaEm("bissexto", "Luiz", "2024-02-29", item);
        vendaEm("marco", "Luiz", "2024-03-01", item);
        var resumo = resumoVendas(LocalDate.of(2024, 2, 1));
        assertEquals(0, pessoa(resumo, "Sem vendas").semana.acertos);
        assertEquals(0, pessoa(resumo, "Lucia").mes.centavos);
        assertEquals(101, pessoa(resumo, "Lucia").semana.centavos);
        assertEquals(2, pessoa(resumo, "Luiz").semana.acertos);
        assertEquals(3, resumo.geral.semana.acertos);
        assertEquals(303, resumo.geral.semana.centavos);
        assertEquals(4, resumo.geral.mes.acertos);
        assertEquals(404, resumo.geral.mes.centavos);
    }

    @Test public void consolidadoCorrigidoEEstornado() throws Exception {
        Produto queijo = novo("Minas", "kg", 1000);
        Produto leite = novo("Integral", "litro", 405);
        vendaEm("r1", "Rita", "2023-06-14", new Item(queijo, 1000, 1000), new Item(leite, 1000, 405));
        vendaEm("r2", "Rui", "2023-06-15", new Item(queijo, 1000, 1000));
        LocalDate dia = LocalDate.of(2023, 6, 15);
        assertEquals(2405, resumoVendas(dia).geral.mes.centavos);
        corrigir("r1", queijo.getId(), "20,00");
        var resumo = resumoVendas(dia);
        var rita = pessoa(resumo, "Rita");
        assertEquals(1, rita.semana.acertos);
        assertEquals(2405, rita.mes.centavos);
        String chave = queijo.getId() + ":kg";
        assertEquals(2000, rita.semana.produtos.get(chave).mil);
        for (Periodo periodo : List.of(resumo.geral.semana, resumo.geral.mes)) {
            assertEquals(2, periodo.acertos);
            assertEquals(3405, periodo.centavos);
            assertEquals(2, periodo.produtos.size());
            assertEquals(3000, periodo.produtos.get(chave).mil);
            assertEquals(3000, periodo.produtos.get(chave).centavos);
            assertEquals("kg", periodo.produtos.get(chave).unidade);
        }
        estornar("r1");
        resumo = resumoVendas(dia);
        assertEquals(0, pessoa(resumo, "Rita").mes.acertos);
        assertEquals(1000, resumo.geral.semana.centavos);
        assertEquals(1000, resumo.geral.mes.centavos);
        assertEquals(1, resumo.geral.mes.produtos.size());
        assertEquals(1000, resumo.geral.semana.produtos.get(chave).mil);
    }

    @Test public void excluirSomenteFuncionarioSemHistorico() throws Exception {
        cadastrar("faf");
        assertTrue(funcionarios().contains("faf"));
        excluirFuncionario("faf");
        assertFalse(funcionarios().contains("faf"));
        assertFalse(resumoVendas(LocalDate.now()).funcionarios.values().stream()
                .anyMatch(f -> f.nome.equals("faf")));
        assertThrows(SQLException.class, () -> excluirFuncionario("faf"));

        Produto produto = novo("Coalhada", "pote", 325);
        vendaEm("protegida", "Lia", "2025-04-18", new Item(produto, 1000, 325));
        assertThrows(SQLException.class, () -> excluirFuncionario("Lia"));
        assertEquals(325, pessoa(resumoVendas(LocalDate.of(2025, 4, 18)), "Lia").mes.centavos);
        estornar("protegida");
        assertThrows(SQLException.class, () -> excluirFuncionario("Lia"));
        assertTrue(funcionarios().contains("Lia"));
    }

    @Test public void migracaoPreservaFechamentoSemHora() throws Exception {
        long backups;
        try (var arquivos = Files.list(banco.getParent())) {
            backups = arquivos.filter(p -> p.toString().contains("-antes-estoque-")).count();
        }
        assertTrue(backups >= 1);
        GerenciadorBanco.inicializarBanco();
        try (var arquivos = Files.list(banco.getParent())) {
            assertEquals(backups, arquivos.filter(p -> p.toString().contains("-antes-estoque-")).count());
        }
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT data, hora, total_geral FROM fechamentos_boletos WHERE id=1")) {
            assertTrue(r.next());
            assertEquals("20/05/2026", r.getString("data"));
            assertNull(r.getString("hora"));
            assertEquals(12345, r.getBigDecimal("total_geral").movePointRight(2).longValueExact());
        }
    }

    @Test public void bonificacaoPorCategoriaEUnidade() {
        assertTrue(temBonificacao("bebida láctea"));
        assertTrue(temBonificacao("LEITE"));
        assertFalse(temBonificacao("Manteiga"));
        assertFalse(temBonificacao("Outros"));
        assertEquals(2000000, calcularQuantidadeComBonificacao(1980000, "Bebida Láctea", "embalagem"));
        assertEquals(1000000, calcularQuantidadeComBonificacao(990000, "Leite", "litro"));
        assertEquals(101000, calcularQuantidadeComBonificacao(100000, "Bebida Láctea", "embalagem"));
        assertEquals(101000, calcularQuantidadeComBonificacao(100000, "Leite", "litro"));
        assertEquals(100000, calcularQuantidadeComBonificacao(100000, "Manteiga", "pote"));
        assertEquals(100000, calcularQuantidadeComBonificacao(100000, "Outros", "kg"));
    }

    @Test public void compraBonificadaCorrigidaEEstornada() throws Exception {
        salvar(null, "Vitamina", "embalagem", 390, 0, "Bebida Láctea", 500, null);
        Produto p = produtos().stream().filter(x -> x.getNome().equals("Vitamina")).findFirst().orElseThrow();
        LocalDate hoje = LocalDate.now();
        long antes = indicadores(hoje)[2];
        Item item = new Item(p, 1980000, 390, 20000);
        registrar("bonus", null, List.of(item), "");
        assertEquals(2000000, produto(p.getId()).getSaldo());
        assertEquals(antes + 1980 * 390, indicadores(hoje)[2]);
        assertThrows(SQLException.class, () -> registrar("venda-bonus", "João", List.of(item), ""));
        salvar(p, "Vitamina", "embalagem", 410, 0, "Outros", 500, null);
        corrigir("bonus", p.getId(), "990");
        corrigir("bonus", p.getId(), "990");
        assertEquals(1000000, produto(p.getId()).getSaldo());
        assertEquals(antes + 990 * 390, indicadores(hoje)[2]);
        estornar("bonus");
        assertEquals(0, produto(p.getId()).getSaldo());
        assertEquals(antes, indicadores(hoje)[2]);
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT bonificacao_mil FROM movimentos WHERE produto=" + p.getId() + " ORDER BY id")) {
            for (long bonus : new long[]{20000, -10000, -10000}) {
                assertTrue(r.next());
                assertEquals(bonus, r.getLong(1));
            }
            assertFalse(r.next());
        }
    }

    @Test public void inteirosEArredondamentoComLimiteDeQuarentaENove() {
        for (String unidade : List.of("kg", "litro", "pote")) {
            assertThrows(IllegalArgumentException.class, () -> validarUnidade(unidade, 125));
            assertEquals(1000, converter(210, 420, unidade, "Produto"));
            assertEquals(2000, converter(840, 420, unidade, "Produto"));
        }
        assertThrows(IllegalArgumentException.class, () -> quantidadeInteira("1,00"));
        assertEquals(1980000, quantidadeInteira("1.980"));
        assertEquals(148000, calcularQuantidadeComBonificacao(147000, "Leite", "litro"));
        assertEquals(150000, calcularQuantidadeComBonificacao(148000, "Leite", "litro"));
        assertEquals(151000, calcularQuantidadeComBonificacao(149000, "Bebida Láctea", "embalagem"));
    }

    @Test public void catalogoUnicoEPrecosAtomicos() throws Exception {
        var nomes = List.of("Leite Pasteurizado Integral Filomena", "Queijo Mussarela Barra G",
                "Manteiga de Leite Pote 200 g", "Manteiga de Leite Pote 500 g",
                "Queijo Mussarela Barra Pequena", "Bebida Láctea Filomena Mor 1000 g",
                "Queijo Mussarela Trança", "Queijo Mussarela Tubular");
        long[] precos = {420,13500,5250,4600,9200,600,0,0};
        var lista = produtos();
        for (int i = 0; i < 6; i++) assertEquals(nomes.get(i), lista.get(i).getNome());
        try (Connection c = GerenciadorBanco.conectar(); PreparedStatement p = c.prepareStatement(
                "SELECT ordem,venda_centavos FROM produtos WHERE nome=?")) {
            for (int i = 0; i < nomes.size(); i++) {
                p.setString(1, nomes.get(i));
                try (ResultSet r = p.executeQuery()) {
                    assertTrue(r.next());
                    assertEquals(i < 6 ? i + 1 : 9999, r.getInt(1));
                    assertEquals(precos[i], r.getLong(2));
                }
            }
        }
        assertEquals(93, lista.get(5).getId());
        assertEquals(1, lista.stream().filter(p -> nomes.get(5).equals(p.getNome())).count());
        int id = lista.get(0).getId();
        var alteracao = new AlteracaoPreco(id, 375, 455);
        assertThrows(SQLException.class, () -> atualizarPrecos(List.of(alteracao, new AlteracaoPreco(-1, 1, 1))));
        assertEquals(420, produto(id).getVenda());
        atualizarPrecos(List.of(alteracao));
        GerenciadorBanco.inicializarBanco();
        assertEquals(455, produto(id).getVenda());
        assertEquals(3.75, produto(id).getPreco(), 0.001);
    }

    @Test public void manteigasPorQuilo() throws Exception {
        GerenciadorBanco.inicializarBanco();
        var lista = produtos();
        assertEquals(1, lista.get(0).getUnidadesPorPreco());
        assertThrows(IllegalArgumentException.class, () -> lista.get(2).validarPrecoVenda(5251));
        assertThrows(SQLException.class, () -> atualizarPrecos(List.of(new AlteracaoPreco(lista.get(2).getId(), 620, 5251))));
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement()) {
            assertEquals(1, s.executeQuery("SELECT count(*) FROM migracoes WHERE chave='manteigas_preco_kg_v1'").getInt(1));
        }
        assertEquals(2000, converter(1500, 5250, "pote", "Manteiga", 5));
        LocalDate hoje = LocalDate.now();
        for (int i : new int[]{2, 3}) {
            Produto p = lista.get(i);
            int fator = i == 2 ? 5 : 2;
            long kg = i == 2 ? 5250 : 4600;
            long unitario = i == 2 ? 1050 : 2300;
            assertEquals(fator, p.getUnidadesPorPreco());
            assertEquals(kg, p.getVenda());
            assertEquals(unitario, p.precoVendaUnitarioCentavos());
            assertEquals(1000, converter(unitario, kg, "pote", p.getNome(), fator));
            long mil = converter(kg, kg, "pote", p.getNome(), fator);
            assertEquals(fator * 1000L, mil);
            String compra = "potes" + i, venda = "manteiga" + i;
            registrar(compra, null, List.of(new Item(p, mil, Math.round(p.getPreco() * 100))), "");
            long[] antes = indicadores(hoje);
            registrar(venda, "Vera", List.of(new Item(p, mil, unitario)), "");
            assertEquals(0, produto(p.getId()).getSaldo());
            var resumo = pessoa(resumoVendas(hoje), "Vera");
            assertEquals(kg, resumo.semana.centavos);
            assertEquals(kg, resumo.mes.centavos);
            assertEquals(-kg, resumo.semana.diferencaCentavos);
            long[] depois = indicadores(hoje);
            for (int k : new int[]{0, 1, 3}) assertEquals(antes[k] + kg, depois[k]);
            corrigir(venda, p.getId(), i == 2 ? "10,50" : "23,00");
            assertEquals(mil - 1000, produto(p.getId()).getSaldo());
            assertEquals(antes[0] + unitario, indicadores(hoje)[0]);
            estornar(venda);
            assertEquals(mil, produto(p.getId()).getSaldo());
            estornar(compra);
        }
    }

    @Test public void diferencaPorAcertoEDia() throws Exception {
        Produto a = novo("Diário A", "pote", 100000);
        Produto b = novo("Diário B", "pote", 8800);
        registrar("seg-dia", "Lara", List.of(new Item(a, 2000, 100000), new Item(b, 1000, 8800)), "",
                new DadosAcerto(200100, 0, 0, 0, 0, List.of(new GastoAcerto("Rota", 12300))));
        registrar("qua-dia", "Marco", List.of(new Item(b, 1000, 8800)), "",
                new DadosAcerto(0, 9000, 0, 0, 0, List.of()));
        LocalDate quarta = LocalDate.of(2032, 12, 22);
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement()) {
            s.executeUpdate("UPDATE operacoes SET data='2032-12-20' WHERE id='seg-dia'");
            s.executeUpdate("UPDATE operacoes SET data='2032-12-22' WHERE id='qua-dia'");
        }
        var resumo = resumoVendas(quarta);
        var lara = pessoa(resumo, "Lara");
        assertEquals(3600, lara.semana.diferencaCentavos);
        assertEquals(3600, lara.mes.diferencaCentavos);
        assertEquals(3800, resumo.geral.mes.diferencaCentavos);
        var dias = resumoDiario(quarta, null);
        assertEquals(7, dias.size());
        assertEquals("Segunda • 20/12", dias.get(0).rotulo);
        assertEquals("Domingo • 26/12", dias.get(6).rotulo);
        assertEquals(1, dias.get(0).acertos);
        assertEquals(208800, dias.get(0).centavos);
        assertEquals(200100, dias.get(0).recebidoCentavos);
        assertEquals(12300, dias.get(0).gastosCentavos);
        assertEquals(196500, dias.get(0).liquidoCentavos);
        assertEquals(3600, dias.get(0).diferencaCentavos);
        assertEquals(0, dias.get(1).acertos);
        assertEquals(200, dias.get(2).diferencaCentavos);
        assertEquals(0, resumoDiario(quarta, "Lara").get(2).acertos);
        assertEquals(217600, dias.stream().mapToLong(d -> d.centavos).sum());
        assertEquals(resumo.geral.semana.diferencaCentavos, dias.stream().mapToLong(d -> d.diferencaCentavos).sum());
        assertEquals(2, produtosDoDia(quarta.minusDays(2), "Lara").size());
        assertTrue(produtosDoDia(quarta, "Lara").isEmpty());
        assertEquals("Diário B", produtosDoDia(quarta, null).get(0).nome);
        corrigir("seg-dia", a.getId(), "1000");
        assertEquals(103600, resumoDiario(quarta, null).get(0).diferencaCentavos);
        estornar("seg-dia");
        assertEquals(200, resumoVendas(quarta).geral.semana.diferencaCentavos);
        assertEquals(0, resumoDiario(quarta, null).get(0).acertos);
    }
    @Test public void vendaLivreEContagem() throws Exception {
        var leite = converterVenda(12642, 420, "litro", "Leite", 1);
        assertEquals(31000, leite.quantidadeMil);
        assertTrue(leite.arredondado);
        assertEquals(12642, leite.valorCentavos);
        var exata = converterVenda(4200, 420, "litro", "Leite", 1);
        assertEquals(10000, exata.quantidadeMil);
        assertFalse(exata.arredondado);
        assertEquals(4200, exata.valorCentavos);
        var manteiga = converterVenda(1500, 5250, "pote", "Manteiga", 5);
        assertEquals(2000, manteiga.quantidadeMil);
        assertTrue(manteiga.arredondado);

        var p = novo("Livre", "litro", 420);
        int id = p.getId();
        var hoje = LocalDate.now();
        long[] antes = indicadores(hoje);
        registrar("livre", "Rita", List.of(new Item(p, leite)), "");
        assertEquals(19000, produto(id).getSaldo());
        assertTrue(produto(id).isEstoqueArredondado());
        var resumo = pessoa(resumoVendas(hoje), "Rita");
        assertEquals(12642, resumo.semana.centavos);
        assertEquals(12642, resumo.mes.centavos);
        assertEquals(12642, resumo.dias.get(hoje.getDayOfWeek().getValue()-1).centavos);
        assertTrue(resumo.semana.produtosOrdenados().get(0).arredondado);
        long[] depois = indicadores(hoje);
        for (int i : new int[]{0,1,3}) assertEquals(antes[i]+12642, depois[i]);
        corrigir("livre", id, "126,43");
        assertEquals(antes[0]+12643, indicadores(hoje)[0]);
        assertEquals(19000, produto(id).getSaldo());
        estornar("livre");
        assertFalse(produto(id).isEstoqueArredondado());
        assertEquals(50000, produto(id).getSaldo());
        assertEquals(antes[0], indicadores(hoje)[0]);
        registrar("contagem", "Rita", List.of(new Item(p, leite)), "");
        assertTrue(produto(id).isEstoqueArredondado());
        ajustar(produto(id), 19000, "Conferido");
        assertFalse(produto(id).isEstoqueArredondado());
    }

    @Test public void migrarSaldoUmaVez() throws Exception {
        int id = novo("Fracionado", "litro", 420).getId();
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement()) {
            s.execute("DELETE FROM migracoes WHERE chave='saldos_inteiros_v1'");
            s.execute("INSERT INTO operacoes(id,tipo,data,motivo) VALUES('legado-fracao','Ajuste','2020-01-01','Legado')");
            s.execute("INSERT INTO movimentos(operacao,produto,nome,unidade,delta) VALUES('legado-fracao',"
                    + id + ",'Fracionado','litro',-18232)");
        }
        assertEquals(31768, produto(id).getSaldo());
        GerenciadorBanco.inicializarBanco();
        GerenciadorBanco.inicializarBanco();
        assertEquals(32000, produto(id).getSaldo());
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement()) {
            assertEquals(1, s.executeQuery("SELECT count(*) FROM movimentos WHERE delta=232 AND produto="+id).getInt(1));
        }
    }

    @Test public void recalcularAcertoLegado() throws Exception {
        var p = novo("Caixa antigo", "pote", 50000);
        registrar("antigo-formula", "Iara", List.of(new Item(p,1000,50000)), "",
                new DadosAcerto(40000,0,0,0,0,List.of(new GastoAcerto("Rota",10000))));
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement()) {
            s.execute("DELETE FROM migracoes WHERE chave='acertos_formula_v1'");
            s.execute("UPDATE acertos_funcionario SET saldo_liquido_centavos=30000,diferenca_centavos=-20000,"
                    + "hora=NULL WHERE operacao_id='antigo-formula'");
        }
        assertEquals(0, pessoa(resumoVendas(LocalDate.now()), "Iara").mes.diferencaCentavos);
        GerenciadorBanco.inicializarBanco();
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT * FROM acertos_funcionario WHERE operacao_id='antigo-formula'")) {
            assertTrue(r.next());
            assertEquals(40000, r.getLong("saldo_liquido_centavos"));
            assertEquals(0, r.getLong("diferenca_centavos"));
            assertNull(r.getString("hora"));
        }
    }

    @Test public void caixaDaRota() throws Exception {
        for (long[] dados : new long[][]{{40000,50000,10000,40000,0},{517500,14050,23940,-9890,527390}}) {
            String nome = "Rota " + dados[0];
            Produto p = novo(nome, "pote", dados[1]);
            registrar(nome, nome, List.of(new Item(p,1000,dados[1])), "",
                    new DadosAcerto(dados[0],0,0,0,0,List.of(new GastoAcerto("Rota",dados[2]))));
            var periodo = pessoa(resumoVendas(LocalDate.now()), nome).semana;
            assertEquals(dados[3], periodo.liquidoCentavos);
            assertEquals(dados[4], periodo.diferencaCentavos);
        }
    }

    @Test public void historicoMensalSemApagar() throws Exception {
        var hoje = LocalDate.now();
        var a = novo("Hist A","litro",420);
        var b = novo("Hist B","pote",200);
        var itens = List.of(new Item(a,converterVenda(421,420,"litro","Hist A",1)), new Item(b,1000,200));
        var dados = new DadosAcerto(100,200,30,400,50,List.of(new GastoAcerto("A",10),new GastoAcerto("B",20)));
        registrar("hist-agora","Nina",itens,"",dados);
        registrar("hist-antigo","Nina",itens,"",dados);
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement()) {
            s.execute("UPDATE operacoes SET data='"+hoje.minusDays(45)+"' WHERE id='hist-antigo'");
        }
        var lista = historicoAcertos(hoje);
        lista.removeIf(h -> !h.funcionario.equals("Nina"));
        assertEquals(1, lista.size());
        var h = lista.get(0);
        assertEquals("hist-agora", h.operacao);
        assertTrue(h.hora.matches("[0-9]{2}:[0-9]{2}"));
        assertEquals(Map.of("Dinheiro",100L,"Pix",200L,"Moeda",30L,"Cheque",400L,"Notinha",50L),h.recebimentos);
        assertEquals(2, h.gastos.size());
        assertEquals("A", h.gastos.get(0).motivo);
        assertEquals(20, h.gastos.get(1).valorCentavos);
        assertEquals(2, h.totais.produtos.size());
        assertEquals(421, h.totais.produtosOrdenados().stream().filter(p -> p.arredondado).findFirst().orElseThrow().centavos);
        assertEquals(591, h.totais.liquidoCentavos);
        assertEquals(189, h.totais.diferencaCentavos);
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement()) {
            assertEquals(2,s.executeQuery("SELECT count(*) FROM operacoes o JOIN movimentos m ON o.id=m.operacao "
                    + "JOIN acertos_funcionario a ON a.operacao_id=o.id WHERE o.id='hist-antigo'").getInt(1));
        }
        estornar("hist-agora");
        assertFalse(historicoAcertos(hoje).stream().anyMatch(x -> x.operacao.equals("hist-agora")));
    }

    @Test public void historicoComprasConsideraCorrecoesEJanela() throws Exception {
        LocalDate hoje = LocalDate.now();
        salvar(null, "Leite do histórico", "litro", 360, 0, "Leite", 420, null);
        Produto p = produtos().stream().filter(x -> x.getNome().equals("Leite do histórico")).findFirst().orElseThrow();
        Item item = new Item(p, 1980000, 360, 20000);
        for (String id : List.of("rom-hoje", "rom-antigo", "rom-estornado"))
            registrar(id, null, List.of(item), "");
        estornar("rom-estornado");
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement()) {
            s.executeUpdate("UPDATE operacoes SET data='" + hoje.minusDays(45) + "' WHERE id='rom-antigo'");
        }
        var lista = historicoCompras(hoje);
        lista.removeIf(h -> !h.id.startsWith("rom-"));
        assertEquals(1, lista.size());
        var compra = lista.get(0);
        assertEquals("rom-hoje", compra.id);
        assertTrue(compra.hora.matches("[0-9]{2}:[0-9]{2}"));
        assertEquals(1, compra.itens.size());
        var i = compra.itens.get(0);
        assertEquals(p.getId(), i.produtoId);
        assertEquals(1980000, i.qtdPagaMil);
        assertEquals(20000, i.bonificacaoMil);
        assertEquals(2000000, i.qtdEntrouMil);
        assertEquals(1980 * 360, i.subtotalPagoCentavos);
        assertEquals(i.subtotalPagoCentavos, compra.totalPagoCentavos);
        corrigir("rom-hoje", p.getId(), "990");
        var corrigida = historicoCompras(hoje).stream().filter(h -> h.id.equals("rom-hoje")).findFirst().orElseThrow();
        assertEquals(990 * 360, corrigida.totalPagoCentavos);
        assertEquals(10000, corrigida.bonificacaoMil);
        assertEquals(1000000, corrigida.itens.get(0).qtdEntrouMil);
        var antiga = historicoCompras(hoje.minusDays(45)).stream().filter(h -> h.id.equals("rom-antigo")).findFirst().orElseThrow();
        assertNull(antiga.hora);
        assertEquals(1980 * 360, antiga.totalPagoCentavos);
        assertEquals(3000000, produto(p.getId()).getSaldo());
    }

    @Test public void contagemFisicaIndependenteEAtomica() throws Exception {
        Produto a = novo("Contagem A", "litro", 420);
        Produto b = novo("Contagem B", "pote", 500);
        ajustar(a, 32000, "Inicial");
        ajustar(b, 55000, "Inicial");
        assertEquals(0, produto(a.getId()).getEstoqueRealMil());
        atualizarEstoqueReal(List.of(new AlteracaoEstoqueReal(a.getId(), 30000),
                new AlteracaoEstoqueReal(b.getId(), 55000)));
        GerenciadorBanco.inicializarBanco();
        Produto primeiro = produto(a.getId()), segundo = produto(b.getId());
        assertEquals(32000, primeiro.getSaldo());
        assertEquals(30000, primeiro.getEstoqueRealMil());
        assertEquals(-2000, primeiro.getDiferencaMil());
        assertEquals(55000, segundo.getSaldo());
        assertEquals(55000, segundo.getEstoqueRealMil());
        assertEquals(0, segundo.getDiferencaMil());
        for (long invalido : new long[]{-1000, 1250}) {
            assertThrows(IllegalArgumentException.class, () -> atualizarEstoqueReal(List.of(
                    new AlteracaoEstoqueReal(a.getId(), 0), new AlteracaoEstoqueReal(b.getId(), invalido))));
            assertEquals(30000, produto(a.getId()).getEstoqueRealMil());
        }
        assertThrows(SQLException.class, () -> atualizarEstoqueReal(List.of(
                new AlteracaoEstoqueReal(a.getId(), 0), new AlteracaoEstoqueReal(-1, 1000))));
        assertEquals(30000, produto(a.getId()).getEstoqueRealMil());
    }
}
