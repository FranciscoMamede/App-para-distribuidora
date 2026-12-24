package com.mycompany.appfilomena.database;

import com.mycompany.appfilomena.model.Produto;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.sql.*;
import java.time.*;
import java.util.*;

public final class Estoque {
    private Estoque() {}

    // Quantidades em milésimos, valores monetários em centavos.
    public static long numero(String texto, int casas) {
        if (texto == null || texto.isBlank()) throw new IllegalArgumentException("Informe um valor.");
        if (casas < 0 || casas > 18) throw new IllegalArgumentException("Precisão inválida.");
        String valor = texto.strip();
        String decimal = casas == 0 ? "" : "(?:,[0-9]{1," + casas + "})?";
        if (!valor.matches("(?:[0-9]+|[0-9]{1,3}(?:[.][0-9]{3})+)" + decimal)) {
            throw new IllegalArgumentException("Informe um número positivo ou zero, com até " + casas
                    + " casas decimais. Use vírgula para decimais e ponto apenas para milhares.");
        }
        try {
            return new BigDecimal(valor.replace(".", "").replace(',', '.')).movePointRight(casas).longValueExact();
        } catch (ArithmeticException | NumberFormatException ex) {
            throw new IllegalArgumentException("O valor é muito grande. Confira os dígitos informados.", ex);
        }
    }

    public static String quantidade(long mil) {
        return BigDecimal.valueOf(mil, 3).stripTrailingZeros().toPlainString().replace('.', ',');
    }

    public static long subtotal(long mil, long centavos) {
        return BigDecimal.valueOf(mil, 3).multiply(BigDecimal.valueOf(centavos))
                .setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    static void instalar(Statement s) throws SQLException {
        s.execute("ALTER TABLE produtos ADD COLUMN unidade TEXT NOT NULL DEFAULT 'unidade'");
        s.execute("UPDATE produtos SET unidade='kg' WHERE eh_por_peso=1");
        s.execute("ALTER TABLE produtos ADD COLUMN ativo INTEGER NOT NULL DEFAULT 1");
        s.execute("CREATE TABLE preferencias(id INTEGER PRIMARY KEY, limite INTEGER NOT NULL)");
        s.execute("INSERT INTO preferencias VALUES(1,5000)");
        s.execute("CREATE TABLE funcionarios(id INTEGER PRIMARY KEY, nome TEXT NOT NULL, chave TEXT UNIQUE NOT NULL)");
        s.execute("CREATE TABLE operacoes(id TEXT PRIMARY KEY, tipo TEXT NOT NULL, data TEXT NOT NULL, motivo TEXT NOT NULL,"
                + " funcionario INTEGER REFERENCES funcionarios, venda INTEGER UNIQUE REFERENCES vendas,"
                + " estorna TEXT UNIQUE REFERENCES operacoes, detalhes TEXT)");
        s.execute("CREATE TABLE movimentos(id INTEGER PRIMARY KEY, operacao TEXT NOT NULL REFERENCES operacoes,"
                + " produto INTEGER NOT NULL REFERENCES produtos, nome TEXT NOT NULL, unidade TEXT NOT NULL,"
                + " delta INTEGER NOT NULL CHECK(delta<>0), preco_centavos INTEGER, UNIQUE(operacao,produto))");
        s.execute("CREATE INDEX por_produto ON movimentos(produto)");
        s.execute("CREATE VIEW saldos AS SELECT p.*, coalesce(sum(m.delta),0) saldo FROM produtos p "
                + "LEFT JOIN movimentos m ON p.id=m.produto GROUP BY p.id");
        s.execute("CREATE TRIGGER sem_negativo BEFORE INSERT ON movimentos WHEN "
                + "(SELECT saldo FROM saldos WHERE id=new.produto)+new.delta<0 "
                + "BEGIN SELECT raise(ABORT,'Saldo insuficiente para esta operação'); END");
    }

    static void instalarRazaoVendas(Statement s) throws SQLException {
        // O CHECK(delta<>0) é preservado. Uma contagem sem diferença ou uma correção
        // apenas financeira é posicionada logo após o último movimento físico.
        s.execute("CREATE TABLE IF NOT EXISTS eventos_sem_delta (id INTEGER PRIMARY KEY, apos INTEGER NOT NULL,"
                + " operacao TEXT UNIQUE NOT NULL REFERENCES operacoes(id), produto INTEGER NOT NULL REFERENCES produtos(id),"
                + " nome TEXT NOT NULL, unidade TEXT NOT NULL, preco_centavos INTEGER, valor_centavos INTEGER, arredondado INTEGER NOT NULL)");
        s.execute("CREATE VIEW IF NOT EXISTS lancamentos_estoque AS SELECT id,0 evento,operacao,produto,nome,unidade,"
                + " delta,preco_centavos,bonificacao_mil,valor_centavos,arredondado FROM movimentos UNION ALL"
                + " SELECT apos,id,operacao,produto,nome,unidade,0,preco_centavos,0,valor_centavos,arredondado FROM eventos_sem_delta");
        // Valores de correções são diferenças assinadas. Somente o último lançamento
        // de cada item determina se a quantidade efetiva foi arredondada.
        s.execute("CREATE VIEW IF NOT EXISTS itens_acerto AS WITH revisoes AS ("
                + " SELECT raiz.id venda,raiz.funcionario,date(raiz.data) dia,m.*,"
                + " row_number() OVER (PARTITION BY raiz.id,m.produto ORDER BY m.id DESC,m.evento DESC) ultima"
                + " FROM lancamentos_estoque m JOIN operacoes o ON o.id=m.operacao"
                + " JOIN operacoes raiz ON raiz.id=coalesce(o.corrige,o.id)"
                + " WHERE raiz.tipo='Venda' AND NOT EXISTS(SELECT 1 FROM operacoes e WHERE e.estorna=raiz.id))"
                + " SELECT venda,funcionario,dia,produto,nome,unidade,preco_centavos,-sum(delta) mil,"
                + " sum(coalesce(valor_centavos,0)) informado,"
                + " -sum(CASE WHEN valor_centavos IS NULL THEN delta ELSE 0 END) legado,"
                + " max(CASE WHEN ultima=1 THEN arredondado END) arredondado,"
                + " min(id) origem FROM revisoes GROUP BY venda,produto HAVING sum(delta)<>0");
    }

    static void inteirarSaldos(Connection c) throws SQLException {
        Map<Integer, Long> saldos = new LinkedHashMap<>();
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT id,saldo FROM saldos WHERE saldo%1000<>0")) {
            while (r.next()) saldos.put(r.getInt(1), r.getLong(2));
        }
        for (var item : saldos.entrySet()) {
            long saldo = item.getValue();
            long delta = 1000 - Math.floorMod(saldo, 1000);
            String id = UUID.randomUUID().toString();
            executar(c, "INSERT INTO operacoes(id,tipo,data,motivo,detalhes) SELECT ?,'Ajuste',?,"
                    + "'Arredondamento para número inteiro',nome||? FROM produtos WHERE id=?",
                    id, LocalDateTime.now().toString(), ": " + quantidade(saldo) + " -> " + quantidade(Math.addExact(saldo,delta)), item.getKey());
            executar(c, "INSERT INTO movimentos(operacao,produto,nome,unidade,delta) SELECT ?,id,nome,unidade,? FROM produtos WHERE id=?",
                    id, delta, item.getKey());
        }
    }

    public static final List<String> CATEGORIAS = List.of("Manteiga", "Leite", "Bebida Láctea", "Outros");

    static void migrarCatalogo(Connection c) throws SQLException {
        try (Statement s = c.createStatement()) {
            s.execute("ALTER TABLE produtos ADD COLUMN categoria TEXT NOT NULL DEFAULT 'Outros'");
            s.execute("ALTER TABLE produtos ADD COLUMN venda_centavos INTEGER");
            s.execute("ALTER TABLE produtos ADD COLUMN minimo INTEGER");
            s.execute("ALTER TABLE produtos ADD COLUMN foto TEXT");
            s.execute("ALTER TABLE operacoes ADD COLUMN corrige TEXT REFERENCES operacoes(id)");
            s.execute("CREATE INDEX revisoes ON operacoes(corrige)");
        }
        referencia(c,"Manteiga Grande","Manteiga de Leite Pote 500 g","Manteiga","pote",1400);
        referencia(c,"Manteiga Pequena","Manteiga de Leite Pote 200 g","Manteiga","pote",620);
        referencia(c,"Mussarela Barra","Queijo Mussarela Barra G","Outros","kg",2500);
        referencia(c,"Mussarela Tubular","Queijo Mussarela Tubular","Outros","kg",2675);
        referencia(c,null,"Leite Pasteurizado Integral Filomena","Leite","litro",360);
        referencia(c,null,"Bebida Láctea Filomena Mor 1000 g","Bebida Láctea","embalagem",390);
        referencia(c,null,"Queijo Mussarela Barra Pequena","Outros","kg",2875);
        referencia(c,null,"Queijo Mussarela Trança","Outros","kg",2875);
    }

    private static void referencia(Connection c,String anterior,String nome,String categoria,String unidade,long custo) throws SQLException {
        Integer id=null;
        try (Statement s=c.createStatement(); ResultSet r=s.executeQuery("SELECT id,nome FROM produtos")) {
            while (r.next()) {
                String atual=nomeCatalogo(r.getString("nome"));
                if (atual.equals(nomeCatalogo(nome)) || (anterior!=null && atual.equals(nomeCatalogo(anterior)))) {
                    if (id!=null) throw new SQLException("Cadastros duplicados para "+nome+". Confira os nomes antes de migrar.");
                    id=r.getInt("id");
                }
            }
        }
        if (id==null) {
            executar(c,"INSERT INTO produtos(nome,categoria,unidade,preco,eh_por_peso) VALUES(?,?,?,?,?)",
                    nome,categoria,unidade,custo/100.0,unidade.equals("kg"));
        } else {
            executar(c,"UPDATE produtos SET nome=?,categoria=?,unidade=?,preco=?,eh_por_peso=? WHERE id=?",
                    nome,categoria,unidade,custo/100.0,unidade.equals("kg"),id);
        }
    }

    private static String nomeCatalogo(String nome) {
        return java.text.Normalizer.normalize(chave(nome), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
    }

    static void migrarManteigas(Connection c) throws SQLException {
        Map<String, Integer> fatores = Map.of("manteiga de leite pote 200 g", 5, "manteiga de leite pote 500 g", 2);
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT id,nome FROM produtos");
             PreparedStatement p = c.prepareStatement("UPDATE produtos SET unidades_por_preco=? WHERE id=?")) {
            while (r.next()) {
                Integer fator = fatores.get(nomeCatalogo(r.getString("nome")));
                if (fator == null) continue;
                p.setInt(1, fator);
                p.setInt(2, r.getInt("id"));
                p.addBatch();
            }
            p.executeBatch();
        }
    }

    static void precosIniciais(Connection c) throws SQLException {
        Map<String, Long> catalogo = new LinkedHashMap<>();
        catalogo.put("Leite Pasteurizado Integral Filomena", 420L);
        catalogo.put("Queijo Mussarela Barra G", 13500L);
        catalogo.put("Manteiga de Leite Pote 200 g", 5250L);
        catalogo.put("Manteiga de Leite Pote 500 g", 4600L);
        catalogo.put("Queijo Mussarela Barra Pequena", 9200L);
        catalogo.put("Bebida Láctea Filomena Mor 1000 g", 600L);
        Map<String, Integer> ordens = new HashMap<>();
        Map<String, Long> precos = new HashMap<>();
        for (var item : catalogo.entrySet()) {
            String nome = nomeCatalogo(item.getKey());
            ordens.put(nome, ordens.size() + 1);
            precos.put(nome, item.getValue());
        }
        try (Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT id,nome FROM produtos WHERE ativo=1");
             PreparedStatement p = c.prepareStatement("UPDATE produtos SET ordem=?, venda_centavos=? WHERE id=?")) {
            while (r.next()) {
                String nome = nomeCatalogo(r.getString("nome"));
                p.setInt(1, ordens.getOrDefault(nome, 9999));
                p.setLong(2, precos.getOrDefault(nome, 0L));
                p.setInt(3, r.getInt("id"));
                p.addBatch();
            }
            p.executeBatch();
        }
    }

    public static final class AlteracaoPreco {
        private final int id;
        private final long custo, venda;

        public AlteracaoPreco(int id, long custo, long venda) {
            if (custo < 0 || venda < 0) throw new IllegalArgumentException("Preço negativo.");
            this.id = id;
            this.custo = custo;
            this.venda = venda;
        }
    }

    public static void atualizarPrecos(List<AlteracaoPreco> alteracoes) throws SQLException {
        transacao(c -> {
            for (AlteracaoPreco a : alteracoes) {
                executar(c, "UPDATE produtos SET preco=?, venda_centavos=? WHERE id=? AND ativo=1 "
                        + "AND ? % unidades_por_preco=0", BigDecimal.valueOf(a.custo, 2), a.venda, a.id, a.venda);
            }
        });
    }

    public static long quantidadeInteira(String texto) {
        if (texto != null && texto.contains(","))
            throw new IllegalArgumentException("Informe uma quantidade inteira, sem vírgula.");
        return numero(texto, 3);
    }

    public static void validarUnidade(String unidade,long mil) {
        if (mil % 1000 != 0)
            throw new IllegalArgumentException("Informe uma quantidade inteira (sem vírgula) para o estoque de " + unidade + ".");
    }

    public static long converter(long valor, long preco, String unidade, String nome) {
        return converter(valor, preco, unidade, nome, 1);
    }

    public static final class ConversaoVenda {
        public final long quantidadeMil, valorCentavos;
        public final boolean arredondado;

        private ConversaoVenda(long mil, long valor, boolean arredondado) {
            this.quantidadeMil = mil;
            this.valorCentavos = valor;
            this.arredondado = arredondado;
        }
    }

    public static long converter(long valor, long preco, String unidade, String nome, int fator) {
        return converterVenda(valor, preco, unidade, nome, fator).quantidadeMil;
    }

    public static ConversaoVenda converterVenda(long valor, long preco, String unidade, String nome, int fator) {
        if (preco <= 0) throw new IllegalArgumentException("Configure o preço de venda de " + nome + " em Alterar preços.");
        if (fator < 1 || valor < 0) throw new IllegalArgumentException("Revise o valor e a unidade de " + nome + ".");
        BigInteger[] divisao = BigInteger.valueOf(valor).multiply(BigInteger.valueOf(fator))
                .divideAndRemainder(BigInteger.valueOf(preco));
        boolean arredondado = divisao[1].signum() > 0;
        BigInteger unidades = arredondado ? divisao[0].add(BigInteger.ONE) : divisao[0];
        try {
            return new ConversaoVenda(Math.multiplyExact(unidades.longValueExact(), 1000L), valor, arredondado);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Quantidade muito grande para " + nome + ".", ex);
        }
    }

    private interface Acao { void executar(Connection c) throws SQLException; }

    private static void transacao(Acao acao) throws SQLException {
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement()) {
            s.execute("PRAGMA foreign_keys=ON");
            c.setAutoCommit(false);
            try {
                acao.executar(c);
                c.commit();
            } catch (RuntimeException | SQLException e) {
                c.rollback();
                throw e;
            }
        }
    }

    private static void executar(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(sql)) {
            for (int i=0; i<args.length; i++) p.setObject(i+1,args[i]);
            if (p.executeUpdate()==0) throw new SQLException("Registro indisponível. Atualize a tela.");
        }
    }

    private static int ultimo(Connection c) throws SQLException {
        try (Statement s=c.createStatement(); ResultSet r=s.executeQuery("SELECT last_insert_rowid()")) {
            return r.getInt(1);
        }
    }

    private static String chave(String nome) {
        if (nome.isBlank()) throw new IllegalArgumentException("Informe o nome.");
        return nome.strip().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);
    }

    public static List<Produto> produtos() throws SQLException {
        try (Connection c=GerenciadorBanco.conectar(); Statement s=c.createStatement();
             ResultSet r=s.executeQuery("SELECT s.*,EXISTS(SELECT 1 FROM itens_acerto i WHERE i.produto=s.id "
                     + "AND i.arredondado=1 AND i.origem>coalesce((SELECT max(m.id) FROM lancamentos_estoque m "
                     + "JOIN operacoes o ON o.id=m.operacao WHERE m.produto=s.id AND o.tipo='Ajuste'),0)) alerta "
                     + "FROM saldos s WHERE ativo=1 ORDER BY ordem ASC, nome COLLATE NOCASE ASC")) {
            List<Produto> lista=new ArrayList<>();
            while (r.next()) {
                Produto p=new Produto(r.getInt("id"),r.getString("nome"),r.getDouble("preco"),r.getBoolean("eh_por_peso"));
                p.setUnidade(r.getString("unidade"));
                p.setUnidadesPorPreco(r.getInt("unidades_por_preco"));
                p.setSaldo(r.getLong("saldo"));
                p.setEstoqueRealMil(r.getLong("estoque_real_mil"));
                p.setEstoqueArredondado(r.getBoolean("alerta"));
                p.configurar(r.getString("categoria"),r.getLong("venda_centavos"),
                        r.getObject("minimo")==null ? null : r.getLong("minimo"));
                lista.add(p);
            }
            return lista;
        }
    }

    public static void salvar(Produto antigo,String nome,String unidade,long preco,long inicial) throws SQLException {
        salvar(antigo,nome,unidade,preco,inicial,antigo==null?"Outros":antigo.getCategoria(),
                antigo==null?0:antigo.getVenda(),antigo==null?null:antigo.getMinimo());
    }

    public static void salvar(Produto antigo,String nome,String unidade,long preco,long inicial,
                              String categoria,long venda,Long minimo) throws SQLException {
        validarUnidade(unidade,inicial);
        if (minimo != null) validarUnidade(unidade, minimo);
        if (antigo != null) antigo.validarPrecoVenda(venda);
        String busca=chave(nome);
        if (unidade.isBlank() || preco<0 || inicial<0) throw new IllegalArgumentException("Revise unidade, preço e quantidade.");
        transacao(c -> {
            try (Statement s=c.createStatement(); ResultSet r=s.executeQuery("SELECT * FROM saldos")) {
                while (r.next()) {
                    if (antigo!=null && r.getInt("id")==antigo.getId()) {
                        if (r.getLong("saldo")!=0 && !unidade.equals(r.getString("unidade")))
                            throw new SQLException("Zere o saldo antes de trocar a unidade.");
                    } else if (busca.equals(chave(r.getString("nome")))) throw new SQLException("Produto já cadastrado.");
                }
            }
            if (antigo!=null) {
                executar(c,"UPDATE produtos SET categoria=?,venda_centavos=?,minimo=?,nome=?,unidade=?,preco=?,eh_por_peso=? WHERE id=? AND ativo=1",
                        categoria,venda,minimo,nome.strip(),unidade,preco/100.0,unidade.equals("kg"),antigo.getId());
            } else {
                executar(c,"INSERT INTO produtos(categoria,venda_centavos,minimo,nome,unidade,preco,eh_por_peso) VALUES(?,?,?,?,?,?,?)",
                        categoria,venda,minimo,nome.strip(),unidade,preco/100.0,unidade.equals("kg"));
                if (inicial>0) ajuste(c,ultimo(c),inicial,"Saldo inicial");
            }
        });
    }

    public static void excluir(Produto p) throws SQLException {
        if (p.getSaldo()!=0) throw new SQLException("Ajuste o saldo para zero antes de excluir.");
        transacao(c -> executar(c,"UPDATE produtos SET ativo=0 WHERE id=? AND ativo=1 AND (SELECT saldo FROM saldos WHERE id=?)=0",
                p.getId(),p.getId()));
    }

    public static final class AlteracaoEstoqueReal {
        public final int produtoId;
        public final long estoqueRealMil;

        public AlteracaoEstoqueReal(int produtoId, long estoqueRealMil) {
            this.produtoId = produtoId;
            this.estoqueRealMil = estoqueRealMil;
        }
    }

    public static void atualizarEstoqueReal(List<AlteracaoEstoqueReal> alteracoes) throws SQLException {
        transacao(c -> {
            for (var a : alteracoes) {
                if (a.estoqueRealMil < 0 || a.estoqueRealMil % 1000 != 0)
                    throw new IllegalArgumentException("O estoque real deve ser um inteiro positivo ou zero.");
                executar(c, "UPDATE produtos SET estoque_real_mil=? WHERE id=? AND ativo=1",
                        a.estoqueRealMil, a.produtoId);
            }
        });
    }

    public static void ajustar(Produto p,long saldo,String motivo) throws SQLException {
        validarUnidade(p.getUnidade(),saldo);
        if (saldo<0 || motivo.isBlank()) throw new SQLException("Informe um novo saldo e o motivo.");
        transacao(c -> {
            try (PreparedStatement s=c.prepareStatement("SELECT saldo FROM saldos WHERE id=? AND ativo=1 AND unidade=?")) {
                s.setInt(1,p.getId());
                s.setString(2,p.getUnidade());
                try (ResultSet r=s.executeQuery()) {
                    if (!r.next() || r.getLong(1)!=p.getSaldo()) throw new SQLException("Saldo alterado. Atualize a tela.");
                }
            }
            validarMovimentoLegado(p.getSaldo());
            ajuste(c,p.getId(),saldo-p.getSaldo(),motivo);
        });
    }

    private static void validarMovimentoLegado(long mil) throws SQLException {
        if (mil % 1000 != 0) throw new SQLException("Esta operação geraria uma movimentação fracionária. "
                + "Revise o registro antigo antes de continuar.");
    }

    private static void ajuste(Connection c,int produto,long delta,String motivo) throws SQLException {
        String id=UUID.randomUUID().toString();
        executar(c,"INSERT INTO operacoes(id,tipo,data,motivo) VALUES(?,'Ajuste',?,?)",id,LocalDateTime.now().toString(),motivo);
        if (delta == 0) {
            executar(c, "INSERT INTO eventos_sem_delta(apos,operacao,produto,nome,unidade,arredondado)"
                    + " SELECT coalesce((SELECT max(id) FROM movimentos),0),?,id,nome,unidade,0 FROM produtos WHERE id=?", id, produto);
        } else {
            executar(c,"INSERT INTO movimentos(operacao,produto,nome,unidade,delta) SELECT ?,id,nome,unidade,? FROM produtos WHERE id=?",
                    id,delta,produto);
        }
    }

    public static boolean temBonificacao(String categoria) {
        return "Leite".equalsIgnoreCase(categoria) || "Bebida Láctea".equalsIgnoreCase(categoria);
    }

    public static long calcularQuantidadeComBonificacao(long pagaMil, String categoria, String unidade) {
        if (pagaMil < 0) throw new IllegalArgumentException("Quantidade comprada inválida.");
        validarUnidade(unidade, pagaMil);
        if (!temBonificacao(categoria)) return pagaMil;
        BigDecimal total = BigDecimal.valueOf(pagaMil, 3).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(99), 10, RoundingMode.HALF_UP);
        BigDecimal inteiro = total.setScale(0, RoundingMode.FLOOR);
        if (total.subtract(inteiro).compareTo(new BigDecimal("0.49")) > 0) inteiro = inteiro.add(BigDecimal.ONE);
        return inteiro.movePointRight(3).longValueExact();
    }

    public static String resumoBonificacoes(List<Item> itens) {
        StringJoiner resumo = new StringJoiner("\n");
        for (Item i : itens) {
            if (i.bonificacaoMil > 0) resumo.add(i.produto.getNome() + ": compra " + quantidade(i.mil)
                    + " + bonificação " + quantidade(i.bonificacaoMil) + " = "
                    + quantidade(i.mil + i.bonificacaoMil) + " " + i.produto.getUnidade());
        }
        return resumo.toString();
    }

    public static final class Item {
        final Produto produto;
        final long mil, preco, bonificacaoMil;
        final String categoriaCompra;
        public final boolean arredondado;
        public final Long valorCentavos;

        public Item(Produto produto, ConversaoVenda venda) {
            this(produto, venda.quantidadeMil, produto.precoVendaUnitarioCentavos(), 0, null, venda);
        }

        long valor() {
            return valorCentavos == null ? subtotal(mil, preco) : valorCentavos;
        }

        public Item(Produto produto,long mil,long preco) {
            this(produto, mil, preco, 0, null);
        }

        public Item(Produto produto, long mil, long preco, long bonificacaoMil) {
            this(produto, mil, preco, bonificacaoMil, produto.getCategoria());
        }

        private Item(Produto produto, long mil, long preco, long bonificacaoMil, String categoriaCompra) {
            this(produto, mil, preco, bonificacaoMil, categoriaCompra, null);
        }

        private Item(Produto produto, long mil, long preco, long bonificacaoMil, String categoriaCompra, ConversaoVenda venda) {
            valorCentavos = venda == null ? null : venda.valorCentavos;
            arredondado = venda != null && venda.arredondado;
            if (venda != null) {
                ConversaoVenda esperada = converterVenda(valorCentavos, produto.getVenda(), produto.getUnidade(),
                        produto.getNome(), produto.getUnidadesPorPreco());
                if (esperada.quantidadeMil != mil || esperada.arredondado != arredondado)
                    throw new IllegalArgumentException("Conversão incompatível com o produto.");
            }
            if (calcularQuantidadeComBonificacao(mil, categoriaCompra, produto.getUnidade()) - mil != bonificacaoMil)
                throw new IllegalArgumentException("Revise a bonificação do produto.");
            this.bonificacaoMil = bonificacaoMil;
            this.categoriaCompra = categoriaCompra;
            if (mil<=0 || preco<0) throw new IllegalArgumentException("Revise a quantidade e o preço.");
            validarUnidade(produto.getUnidade(),mil);
            this.produto=produto;
            this.mil=mil;
            this.preco=preco;
        }
    }

    public static void cadastrar(String nome) throws SQLException {
        transacao(c -> funcionario(c,nome));
    }

    private static int funcionario(Connection c,String nome) throws SQLException {
        try (PreparedStatement p=c.prepareStatement("SELECT id FROM funcionarios WHERE chave=?")) {
            p.setString(1,chave(nome));
            try (ResultSet r=p.executeQuery()) {
                if (r.next()) return r.getInt(1);
            }
        }
        executar(c,"INSERT INTO funcionarios(nome,chave) VALUES(?,?)",nome.strip(),chave(nome));
        return ultimo(c);
    }

    public static void excluirFuncionario(String nome) throws SQLException {
        transacao(c -> {
            int id;
            String sql = "SELECT f.id, EXISTS(SELECT 1 FROM operacoes o WHERE o.funcionario=f.id) "
                    + "FROM funcionarios f WHERE f.chave=?";
            try (PreparedStatement p = c.prepareStatement(sql)) {
                p.setString(1, chave(nome));
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next()) throw new SQLException("Funcionário não encontrado.");
                    if (r.getBoolean(2)) throw new SQLException("Não é possível excluir " + nome
                            + " porque existem vendas ou acertos no histórico desse funcionário.");
                    id = r.getInt(1);
                }
            }
            executar(c, "DELETE FROM funcionarios WHERE id=?", id);
        });
    }

    public static List<String> funcionarios() throws SQLException {
        List<String> nomes = new ArrayList<>();
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT nome FROM funcionarios ORDER BY nome COLLATE NOCASE")) {
            while (r.next()) nomes.add(r.getString(1));
        }
        return nomes;
    }

    public static final class GastoAcerto {
        public final String motivo;
        public final long valorCentavos;

        public GastoAcerto(String motivo, long valorCentavos) {
            if (motivo == null || motivo.isBlank() || valorCentavos <= 0)
                throw new IllegalArgumentException("Informe o motivo e um gasto maior que zero.");
            this.motivo = motivo.strip();
            this.valorCentavos = valorCentavos;
        }
    }

    public static final class DadosAcerto {
        private final long dinheiro, pix, moeda, cheque, notinha;
        private final List<GastoAcerto> gastos;

        public DadosAcerto(long dinheiro, long pix, long moeda, long cheque, long notinha, List<GastoAcerto> gastos) {
            if (dinheiro < 0 || pix < 0 || moeda < 0 || cheque < 0 || notinha < 0)
                throw new IllegalArgumentException("Os recebimentos devem ser positivos ou zero.");
            this.dinheiro = dinheiro;
            this.pix = pix;
            this.moeda = moeda;
            this.cheque = cheque;
            this.notinha = notinha;
            this.gastos = List.copyOf(gastos);
        }

        private void gravar(Connection c, String id, long produtos, String hora) throws SQLException {
            long recebido = Math.addExact(Math.addExact(dinheiro, pix), Math.addExact(moeda, cheque));
            recebido = Math.addExact(recebido, notinha);
            long despesas = 0;
            for (GastoAcerto gasto : gastos) despesas = Math.addExact(despesas, gasto.valorCentavos);
            long liquido = Math.subtractExact(produtos, despesas);
            executar(c, "INSERT INTO acertos_funcionario(operacao_id,dinheiro_centavos,pix_centavos,moeda_centavos,"
                    + "cheque_centavos,notinha_centavos,total_recebido_centavos,total_gastos_centavos,"
                    + "saldo_liquido_centavos,total_produtos_centavos,diferenca_centavos,hora) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
                    id, dinheiro, pix, moeda, cheque, notinha, recebido, despesas, liquido, produtos,
                    Math.subtractExact(recebido, liquido), hora);
            int acerto = ultimo(c);
            for (GastoAcerto gasto : gastos) {
                executar(c, "INSERT INTO gastos_acerto(acerto_id,motivo,valor_centavos) VALUES(?,?,?)",
                        acerto, gasto.motivo, gasto.valorCentavos);
            }
        }
    }

    // Um formulário finalizado tem uma chave estável. Correções são novos lançamentos após estorno.
    public static void registrar(String id,String vendedor,List<Item> itens,String detalhes) throws SQLException {
        registrar(id, vendedor, itens, detalhes, null);
    }

    public static void registrar(String id, String vendedor, List<Item> itens, String detalhes,
                                 DadosAcerto dadosAcerto) throws SQLException {
        boolean venda=vendedor!=null;
        if (itens.isEmpty()) throw new SQLException("Informe os produtos e as quantidades.");
        transacao(c -> {
            try (PreparedStatement p=c.prepareStatement("SELECT 1 FROM operacoes WHERE id=?")) {
                p.setString(1,id);
                try (ResultSet r=p.executeQuery()) {
                    if (r.next()) throw new SQLException("Operação já registrada.");
                }
            }
            LocalDateTime instante = LocalDateTime.now();
            String data = instante.toString();
            long total=0;
            Integer pessoa=null, vendaId=null;
            if (venda) {
                pessoa=funcionario(c,vendedor);
                for (Item i:itens) total=Math.addExact(total,i.valor());
                executar(c,"INSERT INTO vendas(data,total) VALUES(?,?)",data,total/100.0);
                vendaId=ultimo(c);
            }
            String bonus = resumoBonificacoes(itens);
            if (venda && !bonus.isEmpty()) throw new SQLException("Bonificação permitida somente em compras.");
            String historico = bonus.isEmpty() ? detalhes : (Objects.toString(detalhes, "") + "\n" + bonus).strip();
            executar(c,"INSERT INTO operacoes(id,tipo,data,motivo,funcionario,venda,detalhes) VALUES(?,?,?,?,?,?,?)",
                    id,venda?"Venda":"Compra",data,venda?vendedor.strip():"Romaneio",pessoa,vendaId,historico);
            if (venda && dadosAcerto != null) dadosAcerto.gravar(c, id, total, instante.toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")));
            for (Item i:itens) {
                if (!venda && i.valorCentavos != null) throw new SQLException("Valor de venda em uma compra.");
                int produto=i.produto.getId();
                try (PreparedStatement consulta=c.prepareStatement("SELECT venda_centavos,saldo,unidades_por_preco FROM saldos WHERE id=?")) {
                    consulta.setInt(1,produto);
                    try (ResultSet atual=consulta.executeQuery()) {
                        if (venda && (i.preco <= 0 || atual.getLong(1) != i.produto.getVenda()
                                || atual.getInt(3) != i.produto.getUnidadesPorPreco()
                                || i.preco != i.produto.precoVendaUnitarioCentavos()))
                            throw new SQLException("Preço de venda ausente ou alterado. Reabra a conferência.");
                        if (venda && atual.getLong(2)<i.mil)
                    throw new SQLException("Estoque insuficiente para "+i.produto.getNome()+". Disponível: "+quantidade(atual.getLong(2)));
                    }
                }
                executar(c,"INSERT INTO movimentos(operacao,produto,nome,unidade,delta,preco_centavos,bonificacao_mil,categoria_compra,valor_centavos,arredondado)"
                        + " SELECT ?,id,nome,unidade,?,?,?,?,?,? FROM produtos WHERE id=? AND ativo=1 AND unidade=?",
                        id,venda?-i.mil:Math.addExact(i.mil,i.bonificacaoMil),i.preco,i.bonificacaoMil,
                        venda?null:i.categoriaCompra,venda?i.valor():null,i.arredondado?1:0,produto,i.produto.getUnidade());
                if (venda) executar(c,"INSERT INTO itens_venda(venda_id,produto_id,quantidade,subtotal) VALUES(?,?,?,?)",
                        vendaId,produto,i.mil/1000.0,i.valor()/100.0);
            }
        });
    }

    // A linha original guarda o preço praticado. Cada correção acrescenta apenas a diferença.
    public static void corrigir(String original,int produto,String novo) throws SQLException {
        transacao(c -> {
            String sql="SELECT o.venda,m.*,p.unidade atual,p.ativo,m.delta+coalesce((SELECT sum(x.delta) "
                    +"FROM movimentos x JOIN operacoes a ON a.id=x.operacao WHERE a.corrige=o.id AND x.produto=m.produto),0) efetivo, "
                    +"m.bonificacao_mil+coalesce((SELECT sum(x.bonificacao_mil) FROM movimentos x JOIN operacoes a "
                    +"ON a.id=x.operacao WHERE a.corrige=o.id AND x.produto=m.produto),0) bonus_atual "
                    +"FROM operacoes o JOIN movimentos m ON m.operacao=o.id JOIN produtos p ON p.id=m.produto "
                    +"WHERE o.id=? AND m.produto=? AND o.tipo IN ('Compra','Venda') "
                    +"AND NOT EXISTS(SELECT 1 FROM operacoes WHERE estorna=o.id)";
            try (PreparedStatement consulta=c.prepareStatement(sql)) {
                consulta.setString(1,original);
                consulta.setInt(2,produto);
                try (ResultSet r=consulta.executeQuery()) {
                    if (!r.next() || !r.getBoolean("ativo")) throw new SQLException("Operação ou produto indisponível.");
                    String unidade=r.getString("unidade");
                    if (!unidade.equals(r.getString("atual"))) throw new SQLException("Unidade diferente da original.");
                    int venda=r.getInt("venda");
                    long preco=r.getLong("preco_centavos");
                    long anterior=r.getLong("efetivo");
                    ConversaoVenda revisao = venda == 0 ? null : converterVenda(numero(novo,2), preco, unidade, r.getString("nome"), 1);
                    long alvo = venda == 0 ? quantidadeInteira(novo) : -revisao.quantidadeMil;
                    Long diferencaValor = null;
                    if (venda != 0) {
                        try (PreparedStatement q = c.prepareStatement("SELECT * FROM itens_acerto WHERE venda=? AND produto=?")) {
                            q.setString(1, original);
                            q.setInt(2, produto);
                            try (ResultSet item = q.executeQuery()) {
                                if (!item.next()) throw new SQLException("Venda indisponível.");
                                diferencaValor = Math.subtractExact(revisao.valorCentavos, valorItem(item));
                            }
                        }
                    }
                    long bonusAlvo = 0;
                    if (venda == 0) {
                        // Mantém a regra original mesmo se o cadastro mudar. Compras antigas não tinham bônus.
                        long paga = alvo;
                        alvo = calcularQuantidadeComBonificacao(paga, r.getString("categoria_compra"), unidade);
                        bonusAlvo = alvo - paga;
                    }
                    validarUnidade(unidade,alvo);
                    validarMovimentoLegado(anterior);
                    validarMovimentoLegado(r.getLong("bonus_atual"));
                    if (alvo==anterior && (diferencaValor == null || diferencaValor == 0)) return;
                    if (alvo==0) throw new SQLException("Para cancelar a operação inteira, use Estornar.");
                    String id=UUID.randomUUID().toString();
                    executar(c,"INSERT INTO operacoes(id,tipo,data,motivo,corrige) VALUES(?,'Correção',?,?,?)",
                            id,LocalDateTime.now().toString(),"Operação "+original,original);
                    int marca = revisao != null && revisao.arredondado ? 1 : 0;
                    if (alvo == anterior) {
                        executar(c, "INSERT INTO eventos_sem_delta(apos,operacao,produto,nome,unidade,preco_centavos,valor_centavos,arredondado)"
                                + " VALUES((SELECT max(id) FROM movimentos),?,?,?,?,?,?,?)",
                                id,produto,r.getString("nome"),unidade,preco,diferencaValor,marca);
                    } else {
                        executar(c,"INSERT INTO movimentos(operacao,produto,nome,unidade,delta,preco_centavos,bonificacao_mil,valor_centavos,arredondado)"
                                + " VALUES(?,?,?,?,?,?,?,?,?)", id,produto,r.getString("nome"),unidade,alvo-anterior,preco,
                                bonusAlvo-r.getLong("bonus_atual"),diferencaValor,marca);
                    }
                    if (venda!=0) {
                        executar(c,"UPDATE itens_venda SET quantidade=?,subtotal=? WHERE venda_id=? AND produto_id=?",
                                -alvo/1000.0,revisao.valorCentavos/100.0,venda,produto);
                        executar(c,"UPDATE vendas SET total=(SELECT round(sum(subtotal),2) FROM itens_venda WHERE venda_id=?) WHERE id=?",venda,venda);
                    }
                }
            }
        });
    }

    public static void estornar(String original) throws SQLException {
        transacao(c -> {
            String id=UUID.randomUUID().toString();
            executar(c,"INSERT INTO operacoes(id,tipo,data,motivo,estorna) SELECT ?,'Estorno',?,tipo||' • '||motivo,id FROM operacoes "
                    + "WHERE id=? AND tipo IN ('Compra','Venda') AND NOT EXISTS(SELECT 1 FROM operacoes WHERE estorna=?)",
                    id,LocalDateTime.now().toString(),original,original);
            try (PreparedStatement p=c.prepareStatement("SELECT 1 FROM movimentos m JOIN produtos p ON p.id=m.produto "
                    + "WHERE m.operacao=? AND (p.ativo=0 OR p.unidade<>m.unidade)")) {
                p.setString(1,original);
                try (ResultSet r=p.executeQuery()) {
                    if (r.next()) throw new SQLException("Produto excluído ou com unidade diferente. Estorno bloqueado.");
                }
            }
            try (PreparedStatement p = c.prepareStatement("SELECT sum(m.delta),sum(m.bonificacao_mil) FROM movimentos m "
                    + "JOIN operacoes o ON o.id=m.operacao WHERE o.id=? OR o.corrige=? GROUP BY m.produto")) {
                p.setString(1, original);
                p.setString(2, original);
                try (ResultSet r = p.executeQuery()) {
                    while (r.next()) {
                        validarMovimentoLegado(r.getLong(1));
                        validarMovimentoLegado(r.getLong(2));
                    }
                }
            }
            executar(c,"INSERT INTO movimentos(operacao,produto,nome,unidade,delta,preco_centavos,bonificacao_mil,valor_centavos)"
                    + " SELECT ?,m.produto,m.nome,m.unidade,-sum(m.delta),m.preco_centavos,-sum(m.bonificacao_mil),"
                    + " CASE WHEN count(m.valor_centavos)=count(*) THEN -sum(m.valor_centavos) END FROM lancamentos_estoque m"
                    + " JOIN operacoes o ON o.id=m.operacao WHERE o.id=? OR o.corrige=? GROUP BY m.produto HAVING sum(m.delta)<>0",
                    id,original,original);
        });
    }

    public static final class ItemCompraHistorico {
        public final int produtoId;
        public final String nome, unidade;
        public final long qtdEntrouMil, bonificacaoMil, qtdPagaMil, precoUnitarioCentavos, subtotalPagoCentavos;

        private ItemCompraHistorico(ResultSet r) throws SQLException {
            produtoId = r.getInt("produto");
            nome = r.getString("nome");
            unidade = r.getString("unidade");
            qtdEntrouMil = r.getLong("entrada");
            bonificacaoMil = r.getLong("bonus");
            qtdPagaMil = Math.subtractExact(qtdEntrouMil, bonificacaoMil);
            precoUnitarioCentavos = r.getLong("preco_centavos");
            subtotalPagoCentavos = subtotal(qtdPagaMil, precoUnitarioCentavos);
        }
    }

    public static final class ResumoCompraHistorico {
        public final String id, hora;
        public final LocalDate data;
        public final List<ItemCompraHistorico> itens = new ArrayList<>();
        public long totalPagoCentavos, bonificacaoMil;

        private ResumoCompraHistorico(ResultSet r) throws SQLException {
            id = r.getString("id");
            data = LocalDate.parse(r.getString("dia"));
            hora = r.getString("hora");
        }

        private void adicionar(ItemCompraHistorico item) {
            itens.add(item);
            totalPagoCentavos = Math.addExact(totalPagoCentavos, item.subtotalPagoCentavos);
            bonificacaoMil = Math.addExact(bonificacaoMil, item.bonificacaoMil);
        }
    }

    public static List<ResumoCompraHistorico> historicoCompras(LocalDate hoje) throws SQLException {
        // operacoes.data já guarda o horário local ISO. Datas antigas sem hora não devem mostrar 00:00.
        String sql = "SELECT raiz.id, date(raiz.data) dia, CASE WHEN length(raiz.data)>=16 "
                + "THEN strftime('%H:%M',raiz.data) END hora, m.produto,m.nome,m.unidade,m.preco_centavos,"
                + " sum(m.delta) entrada,sum(m.bonificacao_mil) bonus FROM movimentos m"
                + " JOIN operacoes o ON o.id=m.operacao JOIN operacoes raiz ON raiz.id=coalesce(o.corrige,o.id)"
                + " LEFT JOIN produtos p ON p.id=m.produto WHERE raiz.tipo='Compra'"
                + " AND date(raiz.data) BETWEEN ? AND ?"
                + " AND NOT EXISTS(SELECT 1 FROM operacoes e WHERE e.estorna=raiz.id)"
                + " GROUP BY raiz.id,m.produto HAVING sum(m.delta)<>0"
                + " ORDER BY dia DESC,raiz.id DESC,coalesce(p.ordem,9999),m.nome COLLATE NOCASE";
        List<ResumoCompraHistorico> lista = new ArrayList<>();
        try (Connection c = GerenciadorBanco.conectar(); PreparedStatement p = c.prepareStatement(sql)) {
            p.setString(1, hoje.minusMonths(1).toString());
            p.setString(2, hoje.toString());
            try (ResultSet r = p.executeQuery()) {
                ResumoCompraHistorico compra = null;
                while (r.next()) {
                    if (compra == null || !compra.id.equals(r.getString("id"))) {
                        compra = new ResumoCompraHistorico(r);
                        lista.add(compra);
                    }
                    compra.adicionar(new ItemCompraHistorico(r));
                }
            }
        }
        return lista;
    }

    private static long comprasDoMes(Connection c, LocalDate hoje) throws SQLException {
        String sql = "SELECT SUM(m.delta - m.bonificacao_mil), COALESCE(m.preco_centavos, 0) FROM movimentos m "
                + "JOIN operacoes o ON o.id = m.operacao "
                + "JOIN operacoes raiz ON raiz.id = COALESCE(o.corrige, o.id) "
                + "WHERE raiz.tipo = 'Compra' AND date(raiz.data) BETWEEN ? AND ? "
                + "AND NOT EXISTS (SELECT 1 FROM operacoes e WHERE e.estorna = raiz.id) "
                + "GROUP BY raiz.id, m.produto, m.preco_centavos";
        try (PreparedStatement consulta = c.prepareStatement(sql)) {
            consulta.setString(1, hoje.withDayOfMonth(1).toString());
            consulta.setString(2, hoje.toString());
            long total = 0;
            try (ResultSet movimentos = consulta.executeQuery()) {
                while (movimentos.next()) {
                    long valor = subtotal(movimentos.getLong(1), movimentos.getLong(2));
                    total = Math.addExact(total, valor);
                }
            }
            return total;
        }
    }

    private static long valorItem(ResultSet r) throws SQLException {
        return Math.addExact(r.getLong("informado"), subtotal(r.getLong("legado"), r.getLong("preco_centavos")));
    }

    public static long[] indicadores(LocalDate hoje) throws SQLException {
        LocalDate segunda = hoje.with(DayOfWeek.MONDAY);
        LocalDate inicio = hoje.withDayOfMonth(1);
        long[] totais = new long[4];
        // Vendas anteriores à razão de estoque só possuem o total na tabela vendas.
        String sql = "SELECT dia,informado,legado,preco_centavos FROM itens_acerto WHERE dia BETWEEN ? AND ?"
                + " UNION ALL SELECT date(v.data),round(v.total*100),0,0 FROM vendas v WHERE date(v.data) BETWEEN ? AND ?"
                + " AND NOT EXISTS(SELECT 1 FROM operacoes o WHERE o.venda=v.id)";
        try (Connection c = GerenciadorBanco.conectar(); PreparedStatement p = c.prepareStatement(sql)) {
            for (int i : List.of(1, 3)) {
                p.setString(i, (segunda.isBefore(inicio) ? segunda : inicio).toString());
                p.setString(i + 1, hoje.toString());
            }
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    LocalDate dia = LocalDate.parse(r.getString("dia"));
                    long valor = valorItem(r);
                    if (dia.equals(hoje)) totais[0] = Math.addExact(totais[0], valor);
                    if (!dia.isBefore(segunda)) totais[1] = Math.addExact(totais[1], valor);
                    if (!dia.isBefore(inicio)) totais[3] = Math.addExact(totais[3], valor);
                }
            }
            totais[2] = comprasDoMes(c, hoje);
        }
        return totais;
    }

    public static final class ProdutoVendido {
        public final String nome, unidade;
        public final long posicao;
        public long mil, centavos;
        public boolean arredondado;

        private ProdutoVendido(String nome, String unidade, long posicao) {
            this.posicao = posicao;
            this.nome = nome;
            this.unidade = unidade;
        }
    }

    public static final class Periodo {
        public final LocalDate data;
        public final String rotulo;
        public long recebidoCentavos, gastosCentavos, liquidoCentavos, diferencaCentavos;

        private Periodo(LocalDate data) {
            this.data = data;
            if (data == null) {
                rotulo = "";
            } else {
                Locale br = Locale.forLanguageTag("pt-BR");
                String dia = data.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, br).replace("-feira", "");
                rotulo = dia.substring(0, 1).toUpperCase(br) + dia.substring(1) + " • "
                        + data.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM", br));
            }
        }

        public List<ProdutoVendido> produtosOrdenados() {
            var lista = new ArrayList<>(produtos.values());
            lista.sort(Comparator.comparingLong(p -> p.posicao));
            return lista;
        }

        public long centavos;
        public int acertos;
        public final Map<String, ProdutoVendido> produtos = new LinkedHashMap<>();
        private String ultimaVenda;

        // A consulta entrega as linhas de cada venda juntas.
        private void adicionar(String venda, int produto, String nome, String unidade, long mil, long valor, long posicao, ResultSet r) throws SQLException {
            if (!venda.equals(ultimaVenda)) {
                acertos++;
                ultimaVenda = venda;
                recebidoCentavos = Math.addExact(recebidoCentavos, r.getLong("recebido"));
                gastosCentavos = Math.addExact(gastosCentavos, r.getLong("gastos"));
            }
            centavos = Math.addExact(centavos, valor);
            liquidoCentavos = Math.subtractExact(centavos, gastosCentavos);
            diferencaCentavos = Math.subtractExact(recebidoCentavos, liquidoCentavos);
            ProdutoVendido item = produtos.computeIfAbsent(produto + ":" + unidade,
                    chave -> new ProdutoVendido(nome, unidade, posicao));
            item.arredondado |= r.getBoolean("arredondado");
            item.mil = Math.addExact(item.mil, mil);
            item.centavos = Math.addExact(item.centavos, valor);
        }
    }

    public static final class ResumoFuncionario {
        public final String nome;
        public final Periodo semana = new Periodo(null), mes = new Periodo(null);
        public final List<Periodo> dias;

        private ResumoFuncionario(String nome, LocalDate segunda) {
            this.nome = nome;
            List<Periodo> semanaCompleta = new ArrayList<>();
            for (int i = 0; i < 7; i++) semanaCompleta.add(new Periodo(segunda.plusDays(i)));
            dias = List.copyOf(semanaCompleta);
        }
    }

    public static final class ResumoVendas {
        public final LocalDate segunda, domingo, inicioMes, fimMes;
        public final Map<Integer, ResumoFuncionario> funcionarios = new LinkedHashMap<>();
        public final ResumoFuncionario geral;

        public ResumoFuncionario filtrar(String nome) {
            if (nome == null) return geral;
            return funcionarios.values().stream().filter(f -> f.nome.equalsIgnoreCase(nome)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));
        }

        private ResumoVendas(LocalDate data) {
            segunda = data.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            domingo = segunda.plusDays(6);
            geral = new ResumoFuncionario("Total geral", segunda);
            inicioMes = data.withDayOfMonth(1);
            fimMes = data.withDayOfMonth(data.lengthOfMonth());
        }
    }

    public static List<Periodo> resumoDiario(LocalDate referencia, String funcionario) throws SQLException {
        return resumoVendas(referencia).filtrar(funcionario).dias;
    }

    public static List<ProdutoVendido> produtosDoDia(LocalDate dia, String funcionario) throws SQLException {
        return resumoDiario(dia, funcionario).get(dia.getDayOfWeek().getValue() - 1).produtosOrdenados();
    }

    public static ResumoVendas resumoVendas(LocalDate referencia) throws SQLException {
        ResumoVendas resumo = new ResumoVendas(referencia);
        String sql = "WITH itens AS (SELECT m.*, dense_rank() OVER (ORDER BY coalesce(p.ordem,9999),"
                + " m.nome COLLATE NOCASE,m.produto,m.unidade) posicao FROM itens_acerto m"
                + " LEFT JOIN produtos p ON p.id=m.produto WHERE m.dia BETWEEN ? AND ?)"
                + " SELECT f.id,f.nome pessoa,i.*,coalesce(a.total_recebido_centavos,0) recebido,"
                + " coalesce(a.total_gastos_centavos,0) gastos"
                + " FROM funcionarios f LEFT JOIN itens i ON i.funcionario=f.id"
                + " LEFT JOIN acertos_funcionario a ON a.operacao_id=i.venda"
                + " ORDER BY f.nome COLLATE NOCASE,f.id,i.venda,i.nome";
        try (Connection c = GerenciadorBanco.conectar(); PreparedStatement p = c.prepareStatement(sql)) {
            p.setString(1, Collections.min(List.of(resumo.segunda, resumo.inicioMes)).toString());
            p.setString(2, Collections.max(List.of(resumo.domingo, resumo.fimMes)).toString());
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    String pessoa = r.getString("pessoa");
                    var funcionario = resumo.funcionarios.computeIfAbsent(r.getInt("id"),
                            id -> new ResumoFuncionario(pessoa, resumo.segunda));
                    String venda = r.getString("venda");
                    if (venda == null) continue;
                    LocalDate dia = LocalDate.parse(r.getString("dia"));
                    long mil = r.getLong("mil");
                    long valor = valorItem(r);
                    int produto = r.getInt("produto");
                    String nome = r.getString("nome"), unidade = r.getString("unidade");
                    for (var destino : List.of(funcionario, resumo.geral)) {
                        if (!dia.isBefore(resumo.segunda) && !dia.isAfter(resumo.domingo)) {
                            destino.semana.adicionar(venda, produto, nome, unidade, mil, valor, r.getLong("posicao"), r);
                            destino.dias.get(dia.getDayOfWeek().getValue() - 1)
                                    .adicionar(venda, produto, nome, unidade, mil, valor, r.getLong("posicao"), r);
                        }
                        if (!dia.isBefore(resumo.inicioMes) && !dia.isAfter(resumo.fimMes))
                            destino.mes.adicionar(venda, produto, nome, unidade, mil, valor, r.getLong("posicao"), r);
                    }
                }
            }
        }
        return resumo;
    }

    public static final class ResumoAcertoHistorico {
        public final String operacao, funcionario, hora;
        public final long id;
        public final boolean detalhado;
        public final Periodo totais;
        public final Map<String,Long> recebimentos = new LinkedHashMap<>();
        public final List<GastoAcerto> gastos = new ArrayList<>();

        private ResumoAcertoHistorico(ResultSet r) throws SQLException {
            operacao = r.getString("venda");
            funcionario = r.getString("pessoa");
            hora = r.getString("hora");
            detalhado = r.getObject("acerto") != null;
            id = detalhado ? r.getLong("acerto") : r.getLong("venda_id");
            totais = new Periodo(LocalDate.parse(r.getString("dia")));
            if (detalhado) {
                recebimentos.put("Dinheiro", r.getLong("dinheiro_centavos"));
                recebimentos.put("Pix", r.getLong("pix_centavos"));
                recebimentos.put("Moeda", r.getLong("moeda_centavos"));
                recebimentos.put("Cheque", r.getLong("cheque_centavos"));
                recebimentos.put("Notinha", r.getLong("notinha_centavos"));
            }
        }
    }

    public static List<ResumoAcertoHistorico> historicoAcertos(LocalDate hoje) throws SQLException {
        Map<String, ResumoAcertoHistorico> lista = new LinkedHashMap<>();
        String sql = "SELECT i.*, f.nome pessoa, o.venda venda_id, a.id acerto, a.*, "
                + "coalesce(a.total_recebido_centavos,0) recebido, coalesce(a.total_gastos_centavos,0) gastos"
                + " FROM itens_acerto i JOIN operacoes o ON o.id=i.venda JOIN funcionarios f ON f.id=i.funcionario"
                + " LEFT JOIN acertos_funcionario a ON a.operacao_id=i.venda LEFT JOIN produtos p ON p.id=i.produto"
                + " WHERE i.dia BETWEEN ? AND ? ORDER BY o.data DESC,o.venda DESC,coalesce(p.ordem,9999),i.nome COLLATE NOCASE";
        try (Connection c = GerenciadorBanco.conectar(); PreparedStatement p = c.prepareStatement(sql)) {
            p.setString(1, hoje.minusMonths(1).toString());
            p.setString(2, hoje.toString());
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    String venda = r.getString("venda");
                    ResumoAcertoHistorico h = lista.get(venda);
                    if (h == null) {
                        h = new ResumoAcertoHistorico(r);
                        lista.put(venda, h);
                    }
                    h.totais.adicionar(venda, r.getInt("produto"), r.getString("nome"), r.getString("unidade"),
                            r.getLong("mil"), valorItem(r), h.totais.produtos.size(), r);
                }
            }
            try (PreparedStatement q = c.prepareStatement("SELECT a.operacao_id,g.motivo,g.valor_centavos FROM gastos_acerto g"
                    + " JOIN acertos_funcionario a ON a.id=g.acerto_id JOIN operacoes o ON o.id=a.operacao_id"
                    + " WHERE date(o.data) BETWEEN ? AND ? ORDER BY g.id")) {
                q.setString(1, hoje.minusMonths(1).toString());
                q.setString(2, hoje.toString());
                try (ResultSet r = q.executeQuery()) {
                    while (r.next()) {
                        var h = lista.get(r.getString(1));
                        if (h != null) h.gastos.add(new GastoAcerto(r.getString(2), r.getLong(3)));
                    }
                }
            }
        }
        return new ArrayList<>(lista.values());
    }
}
