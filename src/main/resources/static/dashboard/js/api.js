/**
 * Camada de acesso aos endpoints de /reports. Frontend estático servido pelo próprio Spring Boot
 * (src/main/resources/static), então as chamadas são same-origin — sem necessidade de CORS.
 */
const API_BASE = ""; // same-origin: "" resolve para a raiz do host atual

/**
 * Erro de API com o status HTTP e a mensagem do corpo (quando disponível), para diferenciar
 * 400 (formato inválido) / 422 (regra de negócio, ex.: startDate > endDate) de falhas de rede.
 */
class ApiError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

/**
 * Converte um valor de <input type="datetime-local"> (ex.: "2026-07-05T10:30") para o formato
 * ISO-8601 com timezone (Instant) esperado pelo backend, usando o timezone local do navegador.
 */
function toInstantParam(datetimeLocalValue) {
  if (!datetimeLocalValue) return null;
  return new Date(datetimeLocalValue).toISOString();
}

async function fetchJson(path, params = {}) {
  const url = new URL(API_BASE + path, window.location.origin);
  Object.entries(params).forEach(([key, value]) => {
    if (value !== null && value !== undefined && value !== "") {
      url.searchParams.set(key, value);
    }
  });

  let response;
  try {
    response = await fetch(url.toString(), { headers: { Accept: "application/json" } });
  } catch (networkError) {
    throw new ApiError(0, "Falha de rede ao chamar a API. O backend está rodando?");
  }

  if (!response.ok) {
    let message = `Erro ${response.status} ao consultar ${path}`;
    try {
      const body = await response.json();
      message = body.message || body.error || message;
    } catch (_) {
      // corpo não é JSON (ou vazio) — mantém a mensagem genérica
    }
    throw new ApiError(response.status, message);
  }

  return response.json();
}

const ReportsApi = {
  /** GET /reports/weighing-volume?startDate=&endDate= */
  weighingVolumeByBranch(startDate, endDate) {
    return fetchJson("/reports/weighing-volume", { startDate, endDate });
  },

  /** GET /reports/average-margin-by-grain */
  averageMarginByGrain() {
    return fetchJson("/reports/average-margin-by-grain");
  },

  /** GET /reports/supplier-ranking?startDate=&endDate=&limit= */
  supplierRanking(startDate, endDate, limit) {
    return fetchJson("/reports/supplier-ranking", { startDate, endDate, limit });
  },
};
