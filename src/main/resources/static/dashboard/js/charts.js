/**
 * Wrappers finos sobre Chart.js — cada função destrói o gráfico anterior (se existir) e cria um
 * novo, para permitir re-render simples ao reaplicar filtros.
 */
const ChartRegistry = {};

function destroyIfExists(canvasId) {
  if (ChartRegistry[canvasId]) {
    ChartRegistry[canvasId].destroy();
    delete ChartRegistry[canvasId];
  }
}

const PALETTE = ["#2c5f2d", "#97bc62", "#4c8577", "#d9a441", "#7a6c8f", "#c0605a", "#3d7ea6"];

function colorAt(index) {
  return PALETTE[index % PALETTE.length];
}

function renderBarChart(canvasId, labels, data, label) {
  destroyIfExists(canvasId);
  const ctx = document.getElementById(canvasId).getContext("2d");
  ChartRegistry[canvasId] = new Chart(ctx, {
    type: "bar",
    data: {
      labels,
      datasets: [
        {
          label,
          data,
          backgroundColor: labels.map((_, i) => colorAt(i)),
          borderRadius: 4,
        },
      ],
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      plugins: { legend: { display: false } },
      scales: { y: { beginAtZero: true } },
    },
  });
}

function renderGroupedBarChart(canvasId, labels, datasets) {
  destroyIfExists(canvasId);
  const ctx = document.getElementById(canvasId).getContext("2d");
  ChartRegistry[canvasId] = new Chart(ctx, {
    type: "bar",
    data: {
      labels,
      datasets: datasets.map((ds, i) => ({
        ...ds,
        backgroundColor: colorAt(i),
        borderRadius: 4,
      })),
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      scales: { y: { beginAtZero: true } },
    },
  });
}

function renderHorizontalBarChart(canvasId, labels, data, label) {
  destroyIfExists(canvasId);
  const ctx = document.getElementById(canvasId).getContext("2d");
  ChartRegistry[canvasId] = new Chart(ctx, {
    type: "bar",
    data: {
      labels,
      datasets: [
        {
          label,
          data,
          backgroundColor: labels.map((_, i) => colorAt(i)),
          borderRadius: 4,
        },
      ],
    },
    options: {
      indexAxis: "y",
      responsive: true,
      maintainAspectRatio: false,
      plugins: { legend: { display: false } },
      scales: { x: { beginAtZero: true } },
    },
  });
}
