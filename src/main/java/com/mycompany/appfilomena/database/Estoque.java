package com.mycompany.appfilomena.database;

import com.mycompany.appfilomena.model.Produto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.*;
import java.time.*;
import java.util.*;

public final class Estoque {
    private Estoque() {}

    // Quantidades em milésimos, valores monetários em centavos.
    public static long numero(String texto, int casas) {
        String s = texto.trim().replace(',', '.');
        if (!s.matches("[0-9]{1,9}([.][0-9]{1," + casas + "})?"))
            throw new IllegalArgumentException("Informe um número positivo ou zero, com até " + casas + " casas decimais.");
        return new BigDecimal(s).movePointRight(casas).longValueExact();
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
                String atual=chave(r.getString("nome"));
                if (atual.equals(chave(nome)) || (anterior!=null && atual.equals(chave(anterior)))) {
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

    public static void validarUnidade(String unidade,long mil) {
        if (!unidade.equals("kg") && !unidade.equals("litro") && mil%1000!=0)
            throw new IllegalArgumentException("Informe uma quantidade inteira para "+unidade+".");
    }

    public static long converter(long valor,long preco,String unidade,String nome) {
        if (preco<=0) throw new IllegalArgumentException("Peça ao administrador para configurar o preço de venda de "+nome+" em Estoque → Editar.");
        try {
            int casas=unidade.equals("kg") || unidade.equals("litro") ? 3 : 0;
            return BigDecimal.valueOf(valor).divide(BigDecimal.valueOf(preco),casas,RoundingMode.UNNECESSARY)
                    .movePointRight(3).longValueExact();
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException(nome+": o valor deve corresponder a "+(unidade.equals("kg") || unidade.equals("litro")
                    ? "uma quantidade com até três casas decimais." : "uma quantidade inteira. Confira o preço e o valor vendido."));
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
             ResultSet r=s.executeQuery("SELECT * FROM saldos WHERE ativo=1 ORDER BY nome COLLATE NOCASE")) {
            List<Produto> lista=new ArrayList<>();
            while (r.next()) {
                Produto p=new Produto(r.getInt("id"),r.getString("nome"),r.getDouble("preco"),r.getBoolean("eh_por_peso"));
                p.setUnidade(r.getString("unidade"));
                p.setSaldo(r.getLong("saldo"));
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

    public static void ajustar(Produto p,long saldo,String motivo) throws SQLException {
        validarUnidade(p.getUnidade(),saldo);
        if (saldo<0 || saldo==p.getSaldo() || motivo.isBlank()) throw new SQLException("Informe um novo saldo e o motivo.");
        transacao(c -> {
            try (PreparedStatement s=c.prepareStatement("SELECT saldo FROM saldos WHERE id=? AND ativo=1 AND unidade=?")) {
                s.setInt(1,p.getId());
                s.setString(2,p.getUnidade());
                try (ResultSet r=s.executeQuery()) {
                    if (!r.next() || r.getLong(1)!=p.getSaldo()) throw new SQLException("Saldo alterado. Atualize a tela.");
                }
            }
            ajuste(c,p.getId(),saldo-p.getSaldo(),motivo);
        });
    }

    private static void ajuste(Connection c,int produto,long delta,String motivo) throws SQLException {
        String id=UUID.randomUUID().toString();
        executar(c,"INSERT INTO operacoes(id,tipo,data,motivo) VALUES(?,'Ajuste',?,?)",id,LocalDateTime.now().toString(),motivo);
        executar(c,"INSERT INTO movimentos(operacao,produto,nome,unidade,delta) SELECT ?,id,nome,unidade,? FROM produtos WHERE id=?",
                id,delta,produto);
    }

    public static final class Item {
        final Produto produto;
        final long mil, preco;
        public Item(Produto produto,long mil,long preco) {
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

    // Um formulário finalizado tem uma chave estável. Correções são novos lançamentos após estorno.
    public static void registrar(String id,String vendedor,List<Item> itens,String detalhes) throws SQLException {
        boolean venda=vendedor!=null;
        if (itens.isEmpty()) throw new SQLException("Informe os produtos e as quantidades.");
        transacao(c -> {
            try (PreparedStatement p=c.prepareStatement("SELECT 1 FROM operacoes WHERE id=?")) {
                p.setString(1,id);
                try (ResultSet r=p.executeQuery()) {
                    if (r.next()) throw new SQLException("Operação já registrada.");
                }
            }
            String data=LocalDateTime.now().toString();
            Integer pessoa=null, vendaId=null;
            if (venda) {
                pessoa=funcionario(c,vendedor);
                long total=0;
                for (Item i:itens) total=Math.addExact(total,subtotal(i.mil,i.preco));
                executar(c,"INSERT INTO vendas(data,total) VALUES(?,?)",data,total/100.0);
                vendaId=ultimo(c);
            }
            executar(c,"INSERT INTO operacoes(id,tipo,data,motivo,funcionario,venda,detalhes) VALUES(?,?,?,?,?,?,?)",
                    id,venda?"Venda":"Compra",data,venda?vendedor.strip():"Romaneio",pessoa,vendaId,detalhes);
            for (Item i:itens) {
                int produto=i.produto.getId();
                try (PreparedStatement consulta=c.prepareStatement("SELECT venda_centavos,saldo FROM saldos WHERE id=?")) {
                    consulta.setInt(1,produto);
                    try (ResultSet atual=consulta.executeQuery()) {
                        if (venda && (atual.getLong(1)!=i.preco || i.preco<=0))
                            throw new SQLException("Preço de venda ausente ou alterado. Reabra a conferência.");
                        if (venda && atual.getLong(2)<i.mil)
                    throw new SQLException("Estoque insuficiente para "+i.produto.getNome()+". Disponível: "+quantidade(atual.getLong(2)));
                    }
                }
                executar(c,"INSERT INTO movimentos(operacao,produto,nome,unidade,delta,preco_centavos)"
                        + " SELECT ?,id,nome,unidade,?,? FROM produtos WHERE id=? AND ativo=1 AND unidade=?",
                        id,venda?-i.mil:i.mil,i.preco,produto,i.produto.getUnidade());
                if (venda) executar(c,"INSERT INTO itens_venda(venda_id,produto_id,quantidade,subtotal) VALUES(?,?,?,?)",
                        vendaId,produto,i.mil/1000.0,subtotal(i.mil,i.preco)/100.0);
            }
        });
    }

    // A linha original guarda o preço praticado. Cada correção acrescenta apenas a diferença.
    public static void corrigir(String original,int produto,String novo) throws SQLException {
        transacao(c -> {
            String sql="SELECT o.venda,m.*,p.unidade atual,p.ativo,m.delta+coalesce((SELECT sum(x.delta) "
                    +"FROM movimentos x JOIN operacoes a ON a.id=x.operacao WHERE a.corrige=o.id AND x.produto=m.produto),0) efetivo "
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
                    long alvo=venda==0?numero(novo,3):-converter(numero(novo,2),preco,unidade,r.getString("nome"));
                    validarUnidade(unidade,alvo);
                    if (alvo==anterior) return;
                    if (alvo==0) throw new SQLException("Para cancelar a operação inteira, use Estornar.");
                    String id=UUID.randomUUID().toString();
                    executar(c,"INSERT INTO operacoes(id,tipo,data,motivo,corrige) VALUES(?,'Correção',?,?,?)",
                            id,LocalDateTime.now().toString(),"Operação "+original,original);
                    executar(c,"INSERT INTO movimentos(operacao,produto,nome,unidade,delta,preco_centavos) VALUES(?,?,?,?,?,?)",
                            id,produto,r.getString("nome"),unidade,alvo-anterior,preco);
                    if (venda!=0) {
                        executar(c,"UPDATE itens_venda SET quantidade=?,subtotal=? WHERE venda_id=? AND produto_id=?",
                                -alvo/1000.0,subtotal(-alvo,preco)/100.0,venda,produto);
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
            executar(c,"INSERT INTO movimentos(operacao,produto,nome,unidade,delta,preco_centavos)"
                    + " SELECT ?,m.produto,m.nome,m.unidade,-sum(m.delta),m.preco_centavos FROM movimentos m"
                    + " JOIN operacoes o ON o.id=m.operacao WHERE o.id=? OR o.corrige=? GROUP BY m.produto HAVING sum(m.delta)<>0",
                    id,original,original);
        });
    }

    public static long[] indicadores(LocalDate hoje) throws SQLException {
        LocalDate segunda=hoje.with(DayOfWeek.MONDAY);
        try (Connection c=GerenciadorBanco.conectar(); PreparedStatement p=c.prepareStatement(
                "SELECT sum(CASE WHEN dia=? THEN valor ELSE 0 END),sum(CASE WHEN dia>=? THEN valor ELSE 0 END),"
                + "(SELECT count(*) FROM funcionarios),sum(CASE WHEN dia>=? THEN valor ELSE 0 END) FROM "
                + "(SELECT date(v.data) dia,round(v.total*100) valor FROM vendas v LEFT JOIN operacoes o ON o.venda=v.id "
                + "LEFT JOIN operacoes e ON e.estorna=o.id WHERE e.id IS NULL AND date(v.data)<=?)")) {
            p.setString(1,hoje.toString());
            p.setString(2,segunda.toString());
            p.setString(3,hoje.withDayOfMonth(1).toString());
            p.setString(4,hoje.toString());
            try (ResultSet r=p.executeQuery()) {
                return new long[]{r.getLong(1),r.getLong(2),r.getLong(3),r.getLong(4)};
            }
        }
    }
}
