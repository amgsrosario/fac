import { apiFetch, responseError } from "./api";

/** Descarrega o PDF autenticado com o nome atribuído pelo serviço documental. */
export async function downloadDocumentPdf(id: number) {
  const response = await apiFetch(`/api/documentos-comerciais/${id}/pdf`);
  if (!response.ok) throw new Error(await responseError(response));
  if (!(response.headers.get("Content-Type") ?? "").toLowerCase().startsWith("application/pdf")) {
    throw new Error("O serviço não devolveu um PDF válido.");
  }
  const disposition = response.headers.get("Content-Disposition") ?? "";
  const supplied = disposition.match(/filename="([^"]+)"/i)?.[1];
  const filename = supplied && /^[A-Za-z0-9._-]+\.pdf$/i.test(supplied) ? supplied : `documento-${id}.pdf`;
  const url = URL.createObjectURL(await response.blob());
  const link = document.createElement("a");
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
}
