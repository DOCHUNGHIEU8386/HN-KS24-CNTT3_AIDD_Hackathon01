async function parseResponse(res) {
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error(data.error || `Request failed (${res.status})`);
  }
  return data;
}

function postJson(url, body) {
  return fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
}

export async function fetchHealth() {
  return parseResponse(await fetch("/api/health"));
}

export async function fetchServiceTypes() {
  return parseResponse(await fetch("/api/service-types"));
}

export async function fetchCustomers() {
  return parseResponse(await fetch("/api/customers"));
}

export async function fetchOrders({ status = "", serviceType = "", washDate = "" } = {}) {
  const params = new URLSearchParams();
  if (status) params.set("status", status);
  if (serviceType) params.set("serviceType", serviceType);
  if (washDate) params.set("washDate", washDate);
  const query = params.toString();
  return parseResponse(await fetch(`/api/orders${query ? `?${query}` : ""}`));
}

export async function fetchOrderDetail(id) {
  return parseResponse(await fetch(`/api/orders/${id}`));
}

export async function createOrder(payload) {
  return parseResponse(await postJson("/api/orders", payload));
}

export async function markOrderReady(id) {
  return parseResponse(await postJson(`/api/orders/${id}/ready`));
}

export async function rescheduleOrder(id, newWashDate) {
  return parseResponse(await postJson(`/api/orders/${id}/reschedule`, { newWashDate }));
}

export async function pickupOrder(id, payload) {
  return parseResponse(await postJson(`/api/orders/${id}/pickup`, payload));
}

export async function fetchCustomerReport({ from, to }) {
  const params = new URLSearchParams();
  if (from) params.set("from", from);
  if (to) params.set("to", to);
  return parseResponse(await fetch(`/api/reports/customers?${params.toString()}`));
}
