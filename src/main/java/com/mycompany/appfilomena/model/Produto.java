package com.mycompany.appfilomena.model;

public class Produto {
    private int id;
    private String unidade;
    private long saldo;
    private String categoria;
    private long venda;
    private Long minimo;

    public String getCategoria() { return categoria; }
    public long getVenda() { return venda; }
    public Long getMinimo() { return minimo; }
    public void configurar(String categoria, long venda, Long minimo) {
        this.categoria = categoria;
        this.venda = venda;
        this.minimo = minimo;
    }

    public String getUnidade() { return unidade; }
    public void setUnidade(String unidade) { this.unidade = unidade; }
    public long getSaldo() { return saldo; }
    public void setSaldo(long saldo) { this.saldo = saldo; }
    private String nome;
    private double preco;
    private boolean ehPorPeso;

    public Produto(int id, String nome, double preco, boolean ehPorPeso) {
        this.id = id;
        this.nome = nome;
        this.preco = preco;
        this.ehPorPeso = ehPorPeso;
    }

    public Produto(String nome, double preco, boolean ehPorPeso) {
        this.nome = nome;
        this.preco = preco;
        this.ehPorPeso = ehPorPeso;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
    public double getPreco() { return preco; }
    public void setPreco(double preco) { this.preco = preco; }
    public boolean isEhPorPeso() { return ehPorPeso; }
    public void setEhPorPeso(boolean ehPorPeso) { this.ehPorPeso = ehPorPeso; }
}