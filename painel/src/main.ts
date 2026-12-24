import { HttpClient, provideHttpClient } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { bootstrapApplication } from '@angular/platform-browser';
import { timeout } from 'rxjs';

interface Indicadores {
  readonly dataReferencia: string;
  readonly total: number;
  readonly abertos: number;
  readonly emAtendimento: number;
  readonly resolvidos: number;
  readonly vencidos: number;
  readonly porPrioridade: Readonly<Record<'CRITICA' | 'ALTA' | 'MEDIA' | 'BAIXA', number>>;
}

function contagemValida(valor: unknown): valor is number {
  return typeof valor === 'number' && Number.isSafeInteger(valor) && valor >= 0;
}

function indicadoresValidos(valor: unknown, dataEsperada: string): valor is Indicadores {
  if (typeof valor !== 'object' || valor === null) return false;
  const dados = valor as Record<string, unknown>;
  if (dados['dataReferencia'] !== dataEsperada) return false;
  if (!['total', 'abertos', 'emAtendimento', 'resolvidos', 'vencidos']
      .every(campo => contagemValida(dados[campo]))) return false;
  const porPrioridade = dados['porPrioridade'];
  if (typeof porPrioridade !== 'object' || porPrioridade === null ||
      !['CRITICA', 'ALTA', 'MEDIA', 'BAIXA'].every(
        campo => contagemValida((porPrioridade as Record<string, unknown>)[campo]))) return false;
  const m = valor as Indicadores;
  // Each partition must describe the same sample; overdue is a subset of pending.
  return m.abertos + m.emAtendimento + m.resolvidos === m.total &&
    m.vencidos <= m.abertos + m.emAtendimento &&
    m.porPrioridade.CRITICA + m.porPrioridade.ALTA + m.porPrioridade.MEDIA + m.porPrioridade.BAIXA === m.total;
}

type Estado =
  | { tipo: 'carregando' }
  | { tipo: 'erro' }
  | { tipo: 'pronto'; dados: Indicadores };

@Component({
  selector: 'app-painel',
  template: `
    <main>
      <header>
        <p class="selo">Helpdesk · Demonstração</p>
        <h1>Indicadores de atendimento</h1>
        <p>Consulte o SLA de três chamados fictícios em uma data de referência.</p>
      </header>

      <form (submit)="$event.preventDefault(); consultar(data.value)">
        <div>
          <label for="data">Data de referência</label>
          <input id="data" #data type="date" value="2026-01-06" required>
        </div>
        <button type="submit" [disabled]="estado().tipo === 'carregando'">Consultar</button>
      </form>

      @let atual = estado();
      @switch (atual.tipo) {
        @case ('carregando') { <p role="status">Consultando indicadores…</p> }
        @case ('erro') {
          <p role="alert">Não foi possível consultar os indicadores. Confira se a API está ativa e tente novamente.</p>
        }
        @case ('pronto') {
          <p role="status">Referência: <time [attr.datetime]="atual.dados.dataReferencia">{{ formatarData(atual.dados.dataReferencia) }}</time></p>
          <dl aria-label="Indicadores da amostra">
            <div><dt>Total</dt><dd data-testid="total">{{ atual.dados.total }}</dd></div>
            <div><dt>Abertos</dt><dd data-testid="abertos">{{ atual.dados.abertos }}</dd></div>
            <div><dt>Em atendimento</dt><dd data-testid="atendimento">{{ atual.dados.emAtendimento }}</dd></div>
            <div><dt>Resolvidos</dt><dd data-testid="resolvidos">{{ atual.dados.resolvidos }}</dd></div>
            <div><dt>Vencidos</dt><dd data-testid="vencidos">{{ atual.dados.vencidos }}</dd></div>
          </dl>
          <dl aria-label="Chamados por prioridade">
            <div><dt>Crítica</dt><dd data-testid="prioridade-critica">{{ atual.dados.porPrioridade.CRITICA }}</dd></div>
            <div><dt>Alta</dt><dd data-testid="prioridade-alta">{{ atual.dados.porPrioridade.ALTA }}</dd></div>
            <div><dt>Média</dt><dd data-testid="prioridade-media">{{ atual.dados.porPrioridade.MEDIA }}</dd></div>
            <div><dt>Baixa</dt><dd data-testid="prioridade-baixa">{{ atual.dados.porPrioridade.BAIXA }}</dd></div>
          </dl>
        }
      }
    </main>
  `,
})
export class Painel {
  private readonly http = inject(HttpClient);
  protected readonly estado = signal<Estado>({ tipo: 'carregando' });

  constructor() {
    this.buscar();
  }

  protected consultar(data: string): void {
    if (!data || this.estado().tipo === 'carregando') return;
    this.buscar(data);
  }

  protected formatarData(iso: string): string {
    return iso.split('-').reverse().join('/');
  }

  private buscar(data?: string): void {
    this.estado.set({ tipo: 'carregando' });
    this.http.get<unknown>('/api/demo/indicadores', { params: data ? { data } : {} })
      .pipe(timeout(5000)).subscribe({
        next: (dados) => this.estado.set(indicadoresValidos(dados, data ?? '2026-01-06')
          ? { tipo: 'pronto', dados } : { tipo: 'erro' }),
        error: () => this.estado.set({ tipo: 'erro' }),
      });
  }
}

bootstrapApplication(Painel, { providers: [provideHttpClient()] }).catch(console.error);
