import { expect, test } from '@playwright/test';

test('consulta a amostra do Spring pelo proxy e atualiza a data de referência', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Indicadores de atendimento' })).toBeVisible();
  await expect(page.getByRole('status')).toContainText('06/01/2026');
  await expect(page.getByTestId('total')).toHaveText('3');
  for (const id of ['abertos', 'atendimento', 'resolvidos', 'vencidos']) {
    await expect(page.getByTestId(id)).toHaveText('1');
  }
  for (const [id, total] of Object.entries({ critica: '1', alta: '1', media: '1', baixa: '0' })) {
    await expect(page.getByTestId('prioridade-' + id)).toHaveText(total);
  }
  await page.getByLabel('Data de referência').fill('2026-01-07');
  const resposta = page.waitForResponse((r) =>
    r.url().endsWith('/api/demo/indicadores?data=2026-01-07') && r.ok());
  await page.getByRole('button', { name: 'Consultar' }).click();
  expect(await (await resposta).json()).toMatchObject({ total: 3, vencidos: 2 });
  await expect(page.getByRole('status')).toContainText('07/01/2026');
  await expect(page.getByTestId('vencidos')).toHaveText('2');
  await expect(page).toHaveURL('/');
});

test('não consulta com data vazia e mantém a última referência confirmada', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByTestId('total')).toHaveText('3');
  const campo = page.getByLabel('Data de referência');
  await campo.fill('');
  await page.getByRole('button', { name: 'Consultar' }).click();
  expect(await campo.evaluate((campo: HTMLInputElement) => campo.validity.valueMissing)).toBe(true);
  await expect(page.getByRole('status')).toContainText('06/01/2026');
});

test('limpa resultados anteriores em caso de falha e permite uma nova consulta', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByTestId('total')).toHaveText('3');
  await page.route('**/api/demo/indicadores?data=2026-01-07', (route) =>
    route.fulfill({ status: 503, body: 'Indisponível' }), { times: 1 });
  await page.getByLabel('Data de referência').fill('2026-01-07');
  const consultar = page.getByRole('button', { name: 'Consultar' });
  await consultar.click();
  await expect(page.getByRole('alert')).toContainText('Não foi possível consultar');
  await expect(page.getByTestId('total')).toHaveCount(0);
  await expect(page.getByTestId('prioridade-critica')).toHaveCount(0);
  await consultar.click();
  await expect(page.getByTestId('vencidos')).toHaveText('2');
  await expect(page.getByRole('alert')).toHaveCount(0);
});
