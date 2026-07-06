/**
 * Orquestra as 3 seções do dashboard: carrega dados via ReportsApi, renderiza gráfico + tabela,
 * e trata os estados de loading/vazio/erro (400 formato inválido, 422 regra de negócio violada).
 */

/**
 * Renderiza o estado de uma seção como componente Bootstrap: spinner enquanto carrega, alerta
 * (danger/secondary) para erro/vazio, ou nada quando os dados carregaram normalmente.
 */
function setStatus(elementId, kind, message) {
  const el = document.getElementById(elementId);

  if (!kind) {
    el.innerHTML = "";
    return;
  }

  if (kind === "loading") {
    el.innerHTML = `
      <div class="d-flex align-items-center gap-2 text-muted small mb-3">
        <div class="spinner-border spinner-border-sm text-success" role="status"></div>
        <span>${message}</span>
      </div>`;
    return;
  }

  const alertClass = kind === "error" ? "alert-danger" : "alert-secondary";
  el.innerHTML = `<div class="alert ${alertClass} py-2 px-3 mb-3 small">${message}</div>`;
}

function clearTable(tableId) {
  document.querySelector(`#${tableId} tbody`).innerHTML = "";
}

function appendRow(tableId, cells) {
  const tbody = document.querySelector(`#${tableId} tbody`);
  const tr = document.createElement("tr");
  tr.innerHTML = cells.map((c) => `<td>${c}</td>`).join("");
  tbody.appendChild(tr);
}

function formatNumber(value, fractionDigits = 2) {
  if (value === null || value === undefined) return "—";
  return Number(value).toLocaleString("pt-BR", {
    minimumFractionDigits: fractionDigits,
    maximumFractionDigits: fractionDigits,
  });
}

/**
 * Roda uma função de renderização de gráfico isolada de erro: se o Chart.js não carregou (ex.: CDN
 * bloqueado/offline) ou o gráfico falhar por qualquer motivo, a tabela e o restante da página
 * continuam funcionando — só o gráfico específico fica ausente.
 */
function safeRenderChart(renderFn) {
  if (typeof Chart === "undefined") {
    console.warn("Chart.js não carregado — exibindo apenas a tabela.");
    return;
  }
  try {
    renderFn();
  } catch (err) {
    console.error("Falha ao renderizar gráfico:", err);
  }
}

// ==================== Volume por filial ====================

async function loadVolumeReport() {
  const start = toInstantParam(document.getElementById("volume-start").value);
  const end = toInstantParam(document.getElementById("volume-end").value);

  setStatus("volume-status", "loading", "Carregando…");
  clearTable("table-volume");

  try {
    const items = await ReportsApi.weighingVolumeByBranch(start, end);

    if (items.length === 0) {
      setStatus("volume-status", "empty", "Nenhuma pesagem encontrada no período informado.");
      safeRenderChart(() => renderBarChart("chart-volume", [], [], "Peso líquido (t)"));
      return;
    }

    setStatus("volume-status", "", "");

    items.forEach((i) =>
      appendRow("table-volume", [i.branchName, i.weighingCount, formatNumber(i.totalNetWeight)])
    );

    safeRenderChart(() =>
      renderBarChart(
        "chart-volume",
        items.map((i) => i.branchName),
        items.map((i) => Number(i.totalNetWeight)),
        "Peso líquido total (t)"
      )
    );
  } catch (err) {
    setStatus("volume-status", "error", err.status === 422 ? err.message || "Intervalo inválido: data inicial posterior à final." : err.message);
  }
}

document.getElementById("form-volume").addEventListener("submit", (e) => {
  e.preventDefault();
  loadVolumeReport();
});
document.getElementById("volume-clear").addEventListener("click", () => {
  document.getElementById("volume-start").value = "";
  document.getElementById("volume-end").value = "";
  loadVolumeReport();
});

// ==================== Margem média por grão ====================

async function loadMarginReport() {
  setStatus("margin-status", "loading", "Carregando…");
  clearTable("table-margin");

  try {
    const items = await ReportsApi.averageMarginByGrain();

    if (items.length === 0) {
      setStatus("margin-status", "empty", "Nenhum grão com pesagens com snapshot de margem ainda.");
      safeRenderChart(() => renderGroupedBarChart("chart-margin", [], []));
      return;
    }

    setStatus("margin-status", "", "");

    items.forEach((i) =>
      appendRow("table-margin", [
        i.grainTypeName,
        formatNumber(i.averageMarginPercent),
        formatNumber(i.averageSellingPricePerTon),
        i.sampleCount,
      ])
    );

    safeRenderChart(() =>
      renderGroupedBarChart(
        "chart-margin",
        items.map((i) => i.grainTypeName),
        [
          { label: "Margem média (%)", data: items.map((i) => Number(i.averageMarginPercent)) },
          { label: "Preço médio (R$/t)", data: items.map((i) => Number(i.averageSellingPricePerTon)) },
        ]
      )
    );
  } catch (err) {
    setStatus("margin-status", "error", err.message);
  }
}

document.getElementById("margin-refresh").addEventListener("click", loadMarginReport);

// ==================== Ranking de fornecedores ====================

async function loadRankingReport() {
  const start = toInstantParam(document.getElementById("ranking-start").value);
  const end = toInstantParam(document.getElementById("ranking-end").value);
  const limitRaw = document.getElementById("ranking-limit").value;
  const limit = limitRaw ? Number(limitRaw) : null;

  setStatus("ranking-status", "loading", "Carregando…");
  clearTable("table-ranking");

  try {
    const items = await ReportsApi.supplierRanking(start, end, limit);

    if (items.length === 0) {
      setStatus("ranking-status", "empty", "Nenhum fornecedor com entregas no período informado.");
      safeRenderChart(() => renderHorizontalBarChart("chart-ranking", [], [], "Peso líquido (t)"));
      return;
    }

    setStatus("ranking-status", "", "");

    items.forEach((i) =>
      appendRow("table-ranking", [
        i.position,
        i.supplierName,
        formatNumber(i.totalNetWeight),
        i.weighingCount,
      ])
    );

    safeRenderChart(() =>
      renderHorizontalBarChart(
        "chart-ranking",
        items.map((i) => i.supplierName),
        items.map((i) => Number(i.totalNetWeight)),
        "Peso líquido total (t)"
      )
    );
  } catch (err) {
    setStatus(
      "ranking-status",
      "error",
      err.status === 422 ? err.message || "Intervalo ou limit inválido." : err.message
    );
  }
}

document.getElementById("form-ranking").addEventListener("submit", (e) => {
  e.preventDefault();
  loadRankingReport();
});
document.getElementById("ranking-clear").addEventListener("click", () => {
  document.getElementById("ranking-start").value = "";
  document.getElementById("ranking-end").value = "";
  document.getElementById("ranking-limit").value = "";
  loadRankingReport();
});

// ==================== Boot ====================

document.getElementById("api-base-label").textContent = `API: ${window.location.origin}`;

loadVolumeReport();
loadMarginReport();
loadRankingReport();
