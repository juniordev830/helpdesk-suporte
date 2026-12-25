package br.junior.helpdesk;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class HelpdeskService {
    private final List<Chamado> chamados = new ArrayList<>();
    private int nextId = 1;
    private Object dono;

    /** Transfere exclusivamente a escrita de um serviço vazio para uma central. */
    synchronized void vincular(Object chave) {
        java.util.Objects.requireNonNull(chave);
        if (dono != null) throw new IllegalStateException("Serviço já vinculado a uma central");
        if (!chamados.isEmpty()) {
            throw new IllegalArgumentException("Use um serviço sem chamados pré-existentes");
        }
        dono = chave;
    }

    private void verificarEscrita(Object chave) {
        if (dono != chave) {
            throw new IllegalStateException("Altere os chamados pela central vinculada");
        }
    }

    public Chamado abrir(String titulo, Chamado.Prioridade prioridade, LocalDate prazo) {
        return abrir(null, titulo, prioridade, prazo);
    }

    synchronized Chamado abrir(Object chave, String titulo, Chamado.Prioridade prioridade, LocalDate prazo) {
        verificarEscrita(chave);
        var chamado = Chamado.abrir(nextId, titulo, prioridade, prazo);
        chamados.add(chamado);
        nextId++;
        return chamado;
    }

    public Chamado atribuir(int id, String pessoa) {
        return atribuir(null, id, pessoa);
    }

    synchronized Chamado atribuir(Object chave, int id, String pessoa) {
        verificarEscrita(chave);
        var index = indexOf(id);
        var atualizado = chamados.get(index).atribuir(pessoa);
        chamados.set(index, atualizado);
        return atualizado;
    }

    public Chamado resolver(int id) {
        return resolver(null, id);
    }

    synchronized Chamado resolver(Object chave, int id) {
        verificarEscrita(chave);
        var index = indexOf(id);
        var atualizado = chamados.get(index).resolver();
        chamados.set(index, atualizado);
        return atualizado;
    }

    public synchronized List<Chamado> vencidos(LocalDate hoje) {
        return Collections.unmodifiableList(chamados.stream().filter(c -> c.vencido(hoje)).toList());
    }

    /** Retorna uma lista somente leitura com o estado no momento da consulta. */
    public synchronized List<Chamado> listar() {
        return List.copyOf(chamados);
    }

    private int indexOf(int id) {
        var index = java.util.stream.IntStream.range(0, chamados.size())
                .filter(i -> chamados.get(i).id() == id).findFirst().orElse(-1);
        if (index < 0) throw new IllegalArgumentException("Chamado não encontrado: " + id);
        return index;
    }
}
