package com.mycompany.appfilomena.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class Produto {
    private boolean estoqueArredondado;
    public boolean isEstoqueArredondado() { return estoqueArredondado; }
    public void setEstoqueArredondado(boolean valor) { estoqueArredondado = valor; }

    private int unidadesPorPreco = 1;

    public int getUnidadesPorPreco() { return unidadesPorPreco; }
    public void setUnidadesPorPreco(int unidades) {
        if (unidades < 1) throw new IllegalArgumentException("Quantidade por preço inválida.");
        unidadesPorPreco = unidades;
    }

    public void validarPrecoVenda(long centavos) {
        if (centavos % unidadesPorPreco != 0)
            throw new IllegalArgumentException(nome + ": ajuste o preço por kg para que a divisão por "
                    + unidadesPorPreco + " potes resulte em centavos exatos.");
    }

    public long precoVendaUnitarioCentavos() {
        if (venda <= 0) return 0;
        if (unidadesPorPreco == 1) return venda;
        return BigDecimal.valueOf(venda).divide(BigDecimal.valueOf(unidadesPorPreco), 0,
                RoundingMode.HALF_UP).longValueExact();
    }

    private int id;
    private String unidade;
    private long saldo;
    private long estoqueRealMil;

    public long getEstoqueRealMil() { return estoqueRealMil; }
    public void setEstoqueRealMil(long valor) { estoqueRealMil = valor; }
    public long getDiferencaMil() { return estoqueRealMil - saldo; }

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