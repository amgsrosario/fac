import { useEffect, useMemo, useRef, useState } from "react";
import { Paginator } from "primereact/paginator";
import { useNavigate } from "react-router-dom";
import { apiFetch, getAuthSession, hasPermission } from "./api";
import { ColumnSelector, ConfigurableColumn, useConfiguredColumns } from "./ColumnSelector";
import { EntityLookupField, type EntityLookupColumn, type EntityLookupSearchField } from "./ui/fac/components/EntityLookup";
import { money as formatMoney } from "./ui/tuuli/format";

type Page<T> = { content: T[]; totalElements: number; totalPages: number };
type PendingSummaryValue = { moedaId: string; quantidade: number; quantidadeAbertos: number; valorDocumento: number; valorPendente: number };
type CurrentAccountPage = Page<Pendente> & { number: number; size: number; totais: PendingSummaryValue[] };
type ClientAccount = { clienteId: number; clienteNome: string; totais: { moedaId: string; valorPendente: number; creditoDisponivel: number; saldoLiquido: number }[]; alertas: string[]; documentos: { pendenteId: number; tipoDocumentoId: string; serie: string; numeroDocumento: number; estado: string; moedaId: string; valorDocumento: number; valorPendente: number; movimentos: { documentoFinanceiroId: number; tipoDocumentoId: string; serie: string; numeroDocumento: number; dataEmissao: string; anulado: boolean; valorALiquidar: number; descontoValor: number; valorLiquido: number; novoValorPendente: number; dataAplicacao?: string | null }[] }[] };
type Pendente = {
  id: number;
  documentoComercialId: number;
  clienteId: number;
  tipoDocumentoId: string;
  numeroDocumento: number;
  serieDocumento: string;
  valorDocumento: number;
  valorPendente: number;
  dataDocumento: string;
  dataVencimento: string;
  moedaId: string;
};
type Cliente = { id: number; codigo: number; nome: string; nif: string; moedaId?: string | null; mPagamentoId?: string | null; quantidadePendentes: number };
type TipoDocumento = { id: string; descricao: string; areaGestao: number; codigoFiscal?: string | null };
type Serie = { serie: string; tipoDocumentoId: string; nome: string };
type MPagamento = { id: string; nome: string };
type DocumentoFinanceiro = {
  id: number;
  clienteId: number;
  tipoDocumentoId: string;
  tipoDocumentoCodigoFiscal?: string | null;
  serie: string;
  numeroDocumento: number;
  atcud?: string | null;
  temQrFiscal?: boolean;
  qrPayload?: string | null;
  dataEmissao: string;
  dataValor?: string | null;
  valorPagamentoBruto?: number;
  valorDescontoFinanceiro?: number;
  valorPagamentoLiquido: number;
  moedaId: string;
  mPagamentoId: string;
  dataHoraOperacao?: string | null;
  emissorId: string;
  momentoEmissao?: string | null;
  observacoes?: string | null;
  anulado: boolean;
  impresso?: boolean;
  linhas?: LinhaFinanceira[];
};
type DocumentoFinanceiroResumo = Pick<DocumentoFinanceiro,
  "id" | "clienteId" | "tipoDocumentoId" | "serie" | "numeroDocumento" | "dataEmissao"
  | "moedaId" | "valorPagamentoLiquido" | "mPagamentoId" | "emissorId" | "anulado"
>;
type LinhaFinanceira = {
  id: number;
  numeroLinha: number;
  pendenteId: number;
  documentoComercialId?: number | null;
  dataDocumento: string;
  dataVencimento: string;
  tipoDocumentoId: string;
  numeroDocumento: number;
  serieDocumento: string;
  valorDocumento: number;
  valorPendenteAntes: number;
  valorALiquidar: number;
  descontoPercentual: number;
  descontoValor: number;
  valorPagamentoLiquido: number;
  novoValorPendente: number;
  moedaId: string;
};
type DiagnosticoFinanceiro = { referencia: string; podeAnular: boolean; bloqueios: string[] };
type ReceiptForm = {
  differentValueDate: boolean;
  dataValor: string;
  clienteId: string;
  moedaId: string;
  tipoDocumentoId: string;
  serie: string;
  dataEmissao: string;
  valorRecebido: string;
  mPagamentoId: string;
  emissorId: string;
  observacoes: string;
};
type Allocations = Record<number, string>;
type ReceiptPostAction = "DETAIL" | "PDF";
type PendingReceiptRequest = { id: string; payload: unknown; postAction: ReceiptPostAction; snapshot?: { form: ReceiptForm; allocations: Allocations; cliente: Cliente } };
function pendingReceiptStorageKey() { return `tuuli:recebimento-pendente:${getAuthSession()?.codigo ?? "sem-utilizador"}`; }
function readPendingReceipt(): PendingReceiptRequest | null {
  const value = localStorage.getItem(pendingReceiptStorageKey());
  if (!value) return null;
  try { const parsed = JSON.parse(value) as PendingReceiptRequest; return parsed.id && parsed.payload ? parsed : null; }
  catch { return null; }
}

const PENDENTE_COLUMNS: ConfigurableColumn[] = [
  { key: "documento", label: "Documento", visible: true }, { key: "cliente", label: "Cliente", visible: true },
  { key: "emissao", label: "Emissão", visible: false }, { key: "vencimento", label: "Vencimento", visible: true },
  { key: "moeda", label: "Moeda", visible: false }, { key: "original", label: "Original", visible: true },
  { key: "pendente", label: "Pendente", visible: true }, { key: "estado", label: "Estado", visible: true }
];
const FINANCEIRO_COLUMNS: ConfigurableColumn[] = [
  { key: "documento", label: "Documento", visible: true }, { key: "cliente", label: "Cliente", visible: true },
  { key: "data", label: "Data", visible: true }, { key: "modo", label: "Modo", visible: true },
  { key: "moeda", label: "Moeda", visible: false }, { key: "liquido", label: "Líquido", visible: true },
  { key: "emissor", label: "Emissor", visible: false }, { key: "estado", label: "Estado", visible: true }
];
const CLIENT_LOOKUP_COLUMNS: EntityLookupColumn<Cliente>[] = [
  { defaultVisible: true, field: "codigo", filterable: true, globalSearch: true, header: "Código", required: true, sortable: true, width: "7rem" },
  { defaultVisible: true, field: "nome", filterable: true, globalSearch: true, header: "Nome", required: true, sortable: true },
  { defaultVisible: true, field: "nif", filterable: true, globalSearch: true, header: "NIF", sortable: true, width: "9rem" },
];
const CLIENT_SEARCH_FIELDS: EntityLookupSearchField<Cliente>[] = [
  { aliases: ["codigo", "código"], fields: ["codigo"], key: "codigo" },
  { fields: ["nome"], key: "nome" },
  { fields: ["nif"], key: "nif" }
];

export default function PendentesView() {
  const navigate = useNavigate();
  const canManageTreasury = hasPermission("TESOURARIA_GERIR");
  const canAnnul = hasPermission("DOCUMENTO_ANULAR");
  const receiptEditorRef = useRef<HTMLElement | null>(null);
  const newReceiptButtonRef = useRef<HTMLButtonElement | null>(null);
  const receiptSubmittingRef = useRef(false);
  const [pendingReceipt, setPendingReceipt] = useState<PendingReceiptRequest | null>(readPendingReceipt);
  const [receiptConflict, setReceiptConflict] = useState<{ motivo: string; estado: string; recibo: DocumentoFinanceiro | null } | null>(null);
  const [receiptConflictAcknowledged, setReceiptConflictAcknowledged] = useState(false);
  const receiptPendentesRequestRef = useRef(0);
  const [listPendentes, setListPendentes] = useState<Pendente[]>([]);
  const [accountClientId, setAccountClientId] = useState<number | null>(null);
  const [account, setAccount] = useState<ClientAccount | null>(null);
  const [accountError, setAccountError] = useState<string | null>(null);
  const accountRequestRef = useRef(0);
  const [listPendentesTotalElements, setListPendentesTotalElements] = useState(0);
  const [listPendentesTotalPages, setListPendentesTotalPages] = useState(0);
  const [listPendentesTotals, setListPendentesTotals] = useState<PendingSummaryValue[]>([]);
  const [listPendentesLoading, setListPendentesLoading] = useState(false);
  const [listPendentesError, setListPendentesError] = useState<string | null>(null);
  const listPendentesRequestRef = useRef(0);
  const [pendentes, setPendentes] = useState<Pendente[]>([]);
  const [receiptPendentesLoading, setReceiptPendentesLoading] = useState(false);
  const [receiptPendentesError, setReceiptPendentesError] = useState<string | null>(null);
  const [clientes, setClientes] = useState<Cliente[]>([]);
  const [selectedReceiptClient, setSelectedReceiptClient] = useState<Cliente | null>(null);
  const [clientSearch, setClientSearch] = useState("");
  const [clientLookupLoading, setClientLookupLoading] = useState(false);
  const [clientLookupError, setClientLookupError] = useState<string | null>(null);
  const [clientLookupTotal, setClientLookupTotal] = useState(0);
  const clientLookupRequestRef = useRef(0);
  const [financeiros, setFinanceiros] = useState<DocumentoFinanceiroResumo[]>([]);
  const [financeirosTotalElements, setFinanceirosTotalElements] = useState(0);
  const [financeirosTotalPages, setFinanceirosTotalPages] = useState(0);
  const [tipos, setTipos] = useState<TipoDocumento[]>([]);
  const [series, setSeries] = useState<Serie[]>([]);
  const [modos, setModos] = useState<MPagamento[]>([]);
  const [search, setSearch] = useState("");
  const [financeiroDateFrom, setFinanceiroDateFrom] = useState(currentYearStartIso);
  const [financeiroDateTo, setFinanceiroDateTo] = useState(todayIso);
  const [showAnnulledFinanceiros, setShowAnnulledFinanceiros] = useState(false);
  const [financeirosPage, setFinanceirosPage] = useState(0);
  const [financeirosPageSize, setFinanceirosPageSize] = useState(20);
  const [dueFilter, setDueFilter] = useState<"all" | "overdue" | "not-overdue">("all");
  const [excludeSettled, setExcludeSettled] = useState(true);
  const [pendentesPage, setPendentesPage] = useState(0);
  const [pendentesPageSize, setPendentesPageSize] = useState(20);
  const [exportingPendentes, setExportingPendentes] = useState<"pdf" | "xlsx" | null>(null);
  const [loading, setLoading] = useState(true);
  const [message, setMessage] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [receiptOpen, setReceiptOpen] = useState(false);
  const [form, setForm] = useState<ReceiptForm>(emptyReceiptForm());
  const [initialReceiptFormKey, setInitialReceiptFormKey] = useState("");
  const [receiptSubmitting, setReceiptSubmitting] = useState(false);
  const [allocations, setAllocations] = useState<Allocations>({});
  const [manualReceiptValue, setManualReceiptValue] = useState(false);
  const [clientFocusRequest, setClientFocusRequest] = useState(0);
  const [pendenteColumnsOpen, setPendenteColumnsOpen] = useState(false);
  const [financeiroColumnsOpen, setFinanceiroColumnsOpen] = useState(false);
  const [selectedFinanceiroId, setSelectedFinanceiroId] = useState<number | null>(null);
  const [selectedFinanceiro, setSelectedFinanceiro] = useState<DocumentoFinanceiro | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [financeirosLoading, setFinanceirosLoading] = useState(false);
  const financeirosRequestRef = useRef(0);
  const pendenteColumns = useConfiguredColumns("fac.pendentes.colunas", PENDENTE_COLUMNS);
  const financeiroColumns = useConfiguredColumns("fac.recebimentos.colunas", FINANCEIRO_COLUMNS);

  useEffect(() => { loadTesouraria(); }, []);

  useEffect(() => {
    void loadFinanceiros();
  }, [financeirosPage, financeirosPageSize, financeiroDateFrom, financeiroDateTo, showAnnulledFinanceiros]);

  useEffect(() => {
    const timeout = window.setTimeout(() => { void loadContaCorrente(); }, 300);
    return () => window.clearTimeout(timeout);
  }, [pendentesPage, pendentesPageSize, dueFilter, excludeSettled, search]);

  useEffect(() => {
    if (accountClientId !== null && !receiptOpen && !selectedFinanceiroId) void loadClientAccount(accountClientId);
  }, [accountClientId, receiptOpen, selectedFinanceiroId]);

  useEffect(() => {
    if (!receiptOpen) return;
    setClientFocusRequest((current) => current + 1);
  }, [receiptOpen]);

  useEffect(() => {
    if (!receiptOpen) return;
    const timeout = window.setTimeout(() => { void loadReceiptClients(clientSearch); }, 300);
    return () => window.clearTimeout(timeout);
  }, [clientSearch, receiptOpen]);

  async function loadTesouraria() {
    setLoading(true);
    setMessage(null);
    try {
      const [modosPage] = await Promise.all([
        fetchJson<Page<MPagamento>>("/api/mpagamentos?size=100&sort=nome,asc")
      ]);
      setModos(modosPage.content);
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "Não foi possível carregar a tesouraria.");
    } finally {
      setLoading(false);
    }
  }

  async function loadContaCorrente() {
    const requestId = ++listPendentesRequestRef.current;
    setListPendentesLoading(true);
    setListPendentesError(null);
    try {
      const params = new URLSearchParams({
        page: String(pendentesPage),
        size: String(pendentesPageSize),
        vencimento: dueFilter,
        excluirLiquidados: String(excludeSettled)
      });
      if (search.trim()) params.set("search", search.trim());
      const result = await fetchJson<CurrentAccountPage>(`/api/pendentes/conta-corrente?${params}`);
      if (requestId !== listPendentesRequestRef.current) return;
      if (result.content.length === 0 && result.totalElements > 0 && pendentesPage > 0) {
        setPendentesPage(Math.max(0, result.totalPages - 1));
        return;
      }
      setListPendentes(result.content);
      setListPendentesTotalElements(result.totalElements);
      setListPendentesTotalPages(result.totalPages);
      setListPendentesTotals(result.totais);
    } catch (error) {
      if (requestId !== listPendentesRequestRef.current) return;
      setListPendentes([]);
      setListPendentesTotalElements(0);
      setListPendentesTotalPages(0);
      setListPendentesTotals([]);
      setListPendentesError(error instanceof Error ? error.message : "Não foi possível carregar a conta corrente.");
    } finally {
      if (requestId === listPendentesRequestRef.current) setListPendentesLoading(false);
    }
  }

  async function loadClientAccount(clienteId: number) {
    const requestId = ++accountRequestRef.current;
    setAccount(null);
    setAccountError(null);
    try {
      const result = await fetchJson<ClientAccount>(`/api/pendentes/conta-corrente/clientes/${clienteId}/diagnostico`);
      if (requestId === accountRequestRef.current) setAccount(result);
    } catch (error) {
      if (requestId === accountRequestRef.current) setAccountError(error instanceof Error ? error.message : "Não foi possível carregar a conta do cliente.");
    }
  }

  async function loadClientPendentes(cliente: Cliente, reconcile = false) {
    const requestId = ++receiptPendentesRequestRef.current;
    setReceiptPendentesLoading(true);
    setReceiptPendentesError(null);
    try {
      const result = await fetchJson<Pendente[]>(`/api/pendentes/clientes/${cliente.id}/abertos`);
      if (requestId !== receiptPendentesRequestRef.current) return;
      const nextIds = new Set(result.map((item) => item.id));
      let allocationsChanged = false;
      let balanceChanged = false;
      const nextAllocations: Allocations = {};
      if (reconcile) {
        Object.entries(allocations).forEach(([id, value]) => {
          const pending = result.find((item) => item.id === Number(id));
          if (!nextIds.has(Number(id)) || !pending) {
            allocationsChanged = true;
            return;
          }
          if (Number(value || 0) > Number(pending.valorPendente)) {
            allocationsChanged = true;
            balanceChanged = true;
            return;
          }
          nextAllocations[Number(id)] = value;
        });
      }
      setAllocations(nextAllocations);
      setPendentes(result);
      const moedas = [...new Set(result.map((item) => item.moedaId))];
      const moedaDefault = cliente.moedaId ?? "";
      const moedaId = moedas.length === 0 ? (moedaDefault || "EUR")
        : moedaDefault && moedas.includes(moedaDefault) ? moedaDefault
        : moedas.length === 1 ? moedas[0] : "";
      setForm((current) => current.clienteId === String(cliente.id) ? {
        ...current,
        moedaId,
        valorRecebido: allocationsChanged ? "" : current.valorRecebido
      } : current);
      if (allocationsChanged) {
        setManualReceiptValue(false);
        setNotice(balanceChanged
          ? "Os pendentes foram atualizados. Uma distribuição superior ao saldo atual foi removida."
          : "Os pendentes foram atualizados. Uma distribuição associada a um pendente indisponível foi removida.");
      }
      requestAnimationFrame(() => {
        const selector = moedas.length === 1 ? "[data-receipt-value]" : "[data-receipt-currency]";
        receiptEditorRef.current?.querySelector<HTMLElement>(selector)?.focus();
      });
    } catch (error) {
      if (requestId !== receiptPendentesRequestRef.current) return;
      setPendentes([]);
      setReceiptPendentesError(error instanceof Error ? error.message : "Não foi possível carregar os pendentes do cliente.");
    } finally {
      if (requestId === receiptPendentesRequestRef.current) setReceiptPendentesLoading(false);
    }
  }

  async function loadReceiptClients(query: string) {
    const requestId = ++clientLookupRequestRef.current;
    setClientLookupLoading(true);
    setClientLookupError(null);
    try {
      const params = new URLSearchParams({ page: "0", size: "20", sort: "nome,asc", inativo: "false" });
      if (query.trim()) params.set("search", query.trim());
      const result = await fetchJson<Page<Cliente>>(`/api/clientes?${params}`);
      if (requestId !== clientLookupRequestRef.current) return;
      setClientes(result.content.map(cliente => ({...cliente, codigo: cliente.id})));
      setClientLookupTotal(result.totalElements);
    } catch (error) {
      if (requestId !== clientLookupRequestRef.current) return;
      setClientes([]);
      setClientLookupTotal(0);
      setClientLookupError(error instanceof Error ? error.message : "Não foi possível pesquisar clientes.");
    } finally {
      if (requestId === clientLookupRequestRef.current) setClientLookupLoading(false);
    }
  }

  async function loadFinanceiros() {
    const requestId = ++financeirosRequestRef.current;
    setFinanceirosLoading(true);
    setMessage(null);
    try {
      const params = new URLSearchParams({
        page: String(financeirosPage),
        size: String(financeirosPageSize),
        sort: "dataEmissao,desc",
        mostrarAnulados: String(showAnnulledFinanceiros)
      });
      if (financeiroDateFrom) params.set("dataInicial", financeiroDateFrom);
      if (financeiroDateTo) params.set("dataFinal", financeiroDateTo);
      const result = await fetchJson<Page<DocumentoFinanceiroResumo>>(`/api/documentos-financeiros/resumos?${params}`);
      if (requestId !== financeirosRequestRef.current) return;
      if (result.content.length === 0 && result.totalElements > 0 && financeirosPage > 0) {
        setFinanceirosPage(Math.max(0, result.totalPages - 1));
        return;
      }
      setFinanceiros(result.content);
      setFinanceirosTotalElements(result.totalElements);
      setFinanceirosTotalPages(result.totalPages);
    } catch (error) {
      if (requestId !== financeirosRequestRef.current) return;
      setFinanceiros([]);
      setFinanceirosTotalElements(0);
      setFinanceirosTotalPages(0);
      setMessage(error instanceof Error ? error.message : "Não foi possível carregar os recebimentos emitidos.");
    } finally {
      if (requestId === financeirosRequestRef.current) setFinanceirosLoading(false);
    }
  }

  async function openReceipt() {
    setLoading(true);
    setMessage(null);
    setNotice(null);
    try {
      const [tiposPage, seriesPage, modosPage] = await Promise.all([
        fetchJson<Page<TipoDocumento>>("/api/tipos-documento?size=100&sort=descricao,asc"),
        fetchJson<Page<Serie>>("/api/series?size=200&sort=serie,asc"),
        fetchJson<Page<MPagamento>>("/api/mpagamentos?size=100&sort=nome,asc")
      ]);
      const financeirosTipos = tiposPage.content.filter((tipo) => tipo.areaGestao === 3);
      const seriesFinanceiras = seriesPage.content.filter((serie) => financeirosTipos.some((tipo) => tipo.id === serie.tipoDocumentoId));
      const tipoInicial = financeirosTipos[0]?.id ?? "";
      setTipos(financeirosTipos);
      setSeries(seriesFinanceiras);
      setModos(modosPage.content);
      const nextForm = {
        ...emptyReceiptForm(),
        tipoDocumentoId: tipoInicial,
        serie: seriesFinanceiras.find((serie) => serie.tipoDocumentoId === tipoInicial)?.serie ?? "",
        emissorId: getAuthSession()?.codigo ?? ""
      };
      setForm(nextForm);
      setInitialReceiptFormKey(receiptFormKey(nextForm));
      setAllocations({});
      setPendentes([]);
      setReceiptPendentesError(null);
      setManualReceiptValue(false);
      setSelectedReceiptClient(null);
      setClientSearch("");
      setReceiptOpen(true);
      return true;
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "Não foi possível preparar o recebimento.");
      return false;
    } finally {
      setLoading(false);
    }
  }

  function closeReceipt() {
    receiptPendentesRequestRef.current += 1;
    setReceiptOpen(false);
    setInitialReceiptFormKey("");
    setSelectedReceiptClient(null);
    setPendentes([]);
    setReceiptPendentesLoading(false);
    setReceiptPendentesError(null);
    setAllocations({});
    requestAnimationFrame(() => newReceiptButtonRef.current?.focus());
  }

  async function exportPendentes(format: "pdf" | "xlsx") {
    setExportingPendentes(format);
    setMessage(null);
    try {
      const params = new URLSearchParams({ apenasVencidos: String(dueFilter === "overdue") });
      const response = await apiFetch(`/api/listagens/pendentes/exportar/${format}?${params}`);
      if (!response.ok) throw new Error(`Erro HTTP ${response.status}`);
      const blob = await response.blob();
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = filenameFromDisposition(response.headers.get("Content-Disposition")) ?? `pendentes.${format}`;
      link.click();
      URL.revokeObjectURL(url);
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "Não foi possível exportar os pendentes.");
    } finally {
      setExportingPendentes(null);
    }
  }

  function hasReceiptChanges() {
    return Boolean(
      receiptFormKey(form) !== initialReceiptFormKey
      || Object.values(allocations).some((value) => Number(value || 0) > 0)
      || manualReceiptValue
    );
  }

  function backToReceiptList() {
    if (hasReceiptChanges()
        && !window.confirm("Existem dados de um recebimento ainda não emitido. Pretende sair e perder estas alterações?")) {
      return;
    }
    closeReceipt();
  }

  async function openFinancialDetail(documento: Pick<DocumentoFinanceiro, "id">) {
    setSelectedFinanceiroId(documento.id);
    setDetailLoading(true);
    setMessage(null);
    try {
      const detail = await fetchJson<DocumentoFinanceiro>(`/api/documentos-financeiros/${documento.id}`);
      setSelectedFinanceiro(detail);
      requestAnimationFrame(() => document.getElementById("financial-detail-heading")?.focus());
    } catch (error) {
      setSelectedFinanceiro(null);
      setMessage(error instanceof Error ? error.message : "Não foi possível abrir o detalhe do recebimento.");
    } finally {
      setDetailLoading(false);
    }
  }

  function closeFinancialDetail() {
    setSelectedFinanceiroId(null);
    setSelectedFinanceiro(null);
  }

  function selectClient(clienteId: string) {
    if (!clienteId) {
      receiptPendentesRequestRef.current += 1;
      setSelectedReceiptClient(null);
      setPendentes([]);
      setReceiptPendentesLoading(false);
      setReceiptPendentesError(null);
      setForm((current) => ({
        ...current,
        clienteId: "",
        moedaId: "",
        mPagamentoId: "",
        valorRecebido: ""
      }));
      setAllocations({});
      setManualReceiptValue(false);
      return;
    }
    const cliente = clientes.find((item) => item.id === Number(clienteId));
    if (!cliente) return;
    receiptPendentesRequestRef.current += 1;
    setSelectedReceiptClient(cliente ?? null);
    setPendentes([]);
    setReceiptPendentesError(null);
    setForm((current) => ({
      ...current,
      clienteId,
      moedaId: "",
      mPagamentoId: validPaymentMode(modos, cliente.mPagamentoId),
      valorRecebido: ""
    }));
    setAllocations({});
    setManualReceiptValue(false);
    void loadClientPendentes(cliente);
  }

  function distributeReceipt() {
    const target = round6(Number(form.valorRecebido));
    if (!Number.isFinite(target) || target <= 0) {
      setMessage("Indica primeiro um valor recebido positivo.");
      return;
    }
    let remaining = target;
    const next: Allocations = {};
    receiptPendentes.forEach((pendente) => {
      if (remaining <= 0) return;
      const allocated = Math.min(round6(pendente.valorPendente), remaining);
      next[pendente.id] = String(round6(allocated));
      remaining = round6(remaining - allocated);
    });
    setAllocations(next);
    requestAnimationFrame(() => {
      const firstAllocation = receiptEditorRef.current?.querySelector<HTMLInputElement>(".fac-table-input");
      firstAllocation?.focus();
      firstAllocation?.select();
    });
    setMessage(remaining > 0 ? `Ficam ${formatMoney(remaining)} ${form.moedaId} por distribuir porque o valor recebido excede os pendentes disponíveis.` : null);
  }

  function handleReceiptKeyDown(event: React.KeyboardEvent<HTMLElement>) {
    if (event.key === "Escape") {
      event.preventDefault();
      closeReceipt();
      return;
    }
    if (event.key === "Enter" && (event.target as HTMLElement).hasAttribute("data-receipt-value")) {
      event.preventDefault();
      distributeReceipt();
      return;
    }
    if (event.key !== "Tab") return;

    const focusable = receiptEditorRef.current
      ? Array.from(receiptEditorRef.current.querySelectorAll<HTMLElement>(
          'button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'
        )).filter((element) => element.offsetParent !== null)
      : [];
    if (focusable.length === 0) return;

    const first = focusable[0];
    const last = focusable[focusable.length - 1];
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  }

  function changeAllocation(pendente: Pendente, value: string) {
    const amount = value === ""
      ? ""
      : String(round6(Math.max(0, Math.min(Number(value), Number(pendente.valorPendente)))));
    const next = { ...allocations, [pendente.id]: amount };
    const total = round6(sum(Object.values(next).map((item) => Number(item || 0))));
    setAllocations(next);
    if (!manualReceiptValue) {
      setForm((current) => ({ ...current, valorRecebido: total > 0 ? String(total) : "" }));
    }
  }

  function clearAllocations() {
    setAllocations({});
    if (!manualReceiptValue) {
      setForm((current) => ({ ...current, valorRecebido: "" }));
    }
  }

  function toggleAllocation(pendente: Pendente) {
    const currentAmount = round6(Number(allocations[pendente.id] || 0));
    if (currentAmount > 0) {
      changeAllocation(pendente, "");
      return;
    }

    const allocatedElsewhere = round6(sum(
      Object.entries(allocations)
        .filter(([id]) => Number(id) !== pendente.id)
        .map(([, value]) => Number(value || 0))
    ));
    const available = manualReceiptValue
      ? round6(Math.max(0, Number(form.valorRecebido || 0) - allocatedElsewhere))
      : Number(pendente.valorPendente);

    if (available <= 0) {
      setMessage("O valor recebido já está totalmente distribuído.");
      return;
    }

    setMessage(null);
    changeAllocation(pendente, String(Math.min(Number(pendente.valorPendente), available)));
  }

  function handleAllocationInputKeyDown(event: React.KeyboardEvent<HTMLInputElement>, pendente: Pendente) {
    if (event.key !== "Enter") return;
    event.preventDefault();
    changeAllocation(pendente, event.currentTarget.value);
    const currentInput = event.currentTarget;
    requestAnimationFrame(() => {
      const inputs = receiptEditorRef.current
        ? Array.from(receiptEditorRef.current.querySelectorAll<HTMLInputElement>(".tuuli-allocation-input:not([disabled])"))
        : [];
      const nextInput = inputs[inputs.indexOf(currentInput) + 1];
      if (nextInput) {
        nextInput.focus();
        nextInput.select();
      }
    });
  }

  async function submitReceiptRequest(attempt: PendingReceiptRequest) {
    if (receiptSubmittingRef.current) return;
    receiptSubmittingRef.current = true;
    setReceiptSubmitting(true);
    setLoading(true);
    setMessage(null);
    try {
      const response = await apiFetch("/api/documentos-financeiros", {
        method: "POST",
        headers: { "Content-Type": "application/json", "Idempotency-Key": attempt.id },
        body: JSON.stringify(attempt.payload)
      });
      let created: DocumentoFinanceiro;
      if (!response.ok) {
        const reason = await responseError(response);
        if (response.status === 409) {
          const status = await apiFetch(`/api/documentos-financeiros/pedidos/${attempt.id}/consultar`, {
            method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(attempt.payload)
          });
          if (!status.ok) throw new Error("Não foi possível confirmar o pedido. Mantém-se bloqueado para evitar duplicação.");
          const result = await status.json() as { estado: string; recibo: DocumentoFinanceiro | null };
          if (result.estado === "CONFIRMADO" && result.recibo) created = result.recibo;
          else {
            setReceiptConflict({ motivo: reason, estado: result.estado, recibo: result.recibo });
            setReceiptConflictAcknowledged(false);
            throw new Error(reason);
          }
        } else {
          if ([400, 404, 422].includes(response.status)) {
            localStorage.removeItem(pendingReceiptStorageKey());
            setPendingReceipt(null);
          }
          throw new Error(reason);
        }
      } else created = await response.json() as DocumentoFinanceiro;
      localStorage.removeItem(pendingReceiptStorageKey());
      setPendingReceipt(null);
      setReceiptConflict(null);
      closeReceipt();
      setNotice(`${financialReference(created)} emitido por ${formatMoney(created.valorPagamentoLiquido)} ${created.moedaId}. Pendentes atualizados.`);
      await loadTesouraria();
      await loadContaCorrente();
      await loadFinanceiros();
      await openFinancialDetail(created);
      if (attempt.postAction === "PDF") await openFinancialPdf(created);
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "Não foi possível confirmar o recebimento.");
    } finally {
      receiptSubmittingRef.current = false;
      setReceiptSubmitting(false);
      setLoading(false);
    }
  }

  async function correctRejectedReceipt() {
    if (!pendingReceipt || !receiptConflict || receiptSubmittingRef.current
        || !["NAO_REGISTADO", "OUTRO_PEDIDO"].includes(receiptConflict.estado)
        || (receiptConflict.estado === "OUTRO_PEDIDO" && !receiptConflictAcknowledged)) return;
    if (!receiptOpen) {
      const snapshot = pendingReceipt.snapshot;
      if (!snapshot) {
        setMessage("Os dados guardados não permitem recuperar o formulário. Consulte o responsável antes de continuar.");
        return;
      }
      let pendentesAtuais: Pendente[];
      try {
        pendentesAtuais = await fetchJson<Pendente[]>(`/api/pendentes/clientes/${snapshot.cliente.id}/abertos`);
      } catch (error) {
        setMessage(error instanceof Error ? error.message : "Não foi possível recuperar os pendentes do cliente.");
        return;
      }
      if (!await openReceipt()) return;
      setSelectedReceiptClient(snapshot.cliente);
      setForm(snapshot.form);
      setPendentes(pendentesAtuais);
      setAllocations(snapshot.allocations);
      setManualReceiptValue(true);
    }
    localStorage.removeItem(pendingReceiptStorageKey());
    setPendingReceipt(null);
    setReceiptConflict(null);
    setMessage("Pedido recusado. Confirme a lista de recibos antes de corrigir e voltar a emitir.");
  }

  async function issueReceipt(postAction: ReceiptPostAction = "DETAIL") {
    if (receiptSubmittingRef.current) return;
    if (pendingReceipt) {
      setMessage("Existe um pedido de recibo por confirmar. Recupera esse pedido antes de iniciar outro.");
      return;
    }
    if (receiptPendentesLoading || receiptPendentesError) { setMessage("Aguarde a consulta dos pendentes antes de emitir."); return; }
    const validation = validateReceipt(form, receiptPendentes, allocations, isRc);
    if (validation) { setMessage(validation); return; }
    const cliente = receiptCliente;
    const porConta = round6(receiptTarget - allocatedTotal);
    if (porConta > 0 && !window.confirm(`Registar ${formatMoney(porConta)} ${form.moedaId} como recebimento por conta para aplicação posterior?`)) return;
    const pdfMessage = postAction === "PDF" ? " O PDF será aberto após a emissão." : "";
    if (!window.confirm(`Confirmar a emissão deste recibo de ${formatMoney(receiptTarget)} ${form.moedaId} para ${cliente?.nome ?? form.clienteId}? Após a emissão, o documento deixa de poder ser editado.${pdfMessage}`)) return;
    const payload = {
      tipoDocumentoId: form.tipoDocumentoId, serie: form.serie, dataEmissao: form.dataEmissao,
      dataValor: isRc ? (form.differentValueDate ? form.dataValor : form.dataEmissao) : null,
      clienteId: Number(form.clienteId), moedaId: form.moedaId, mPagamentoId: form.mPagamentoId,
      dataHoraOperacao: null, emissorId: form.emissorId, observacoes: blankToNull(form.observacoes),
      ...(porConta > 0 ? { valorRecebido: receiptTarget, confirmadoPorConta: true } : {}),
      linhas: allocatedLines.map(({ pendente, amount }) => ({ pendenteId: pendente.id, valorALiquidar: amount, descontoPercentual: 0, descontoValor: 0 }))
    };
    const attempt: PendingReceiptRequest = { id: crypto.randomUUID(), payload, postAction, ...(cliente ? { snapshot: { form, allocations, cliente } } : {}) };
    try { localStorage.setItem(pendingReceiptStorageKey(), JSON.stringify(attempt)); }
    catch { setMessage("Não foi possível guardar a referência do pedido. A emissão não foi iniciada."); return; }
    setPendingReceipt(attempt);
    await submitReceiptRequest(attempt);
  }

  async function annulFinancial(documento: DocumentoFinanceiro) {
    setLoading(true);
    setMessage(null);
    setNotice(null);
    try {
      const diagnostico = await fetchJson<DiagnosticoFinanceiro>(`/api/documentos-financeiros/${documento.id}/diagnostico`);
      if (!diagnostico.podeAnular) {
        setMessage(diagnostico.bloqueios.join(" ") || "Este documento financeiro não pode ser anulado.");
        return;
      }
      if (!window.confirm(`Anular este recibo? Os valores liquidados em ${diagnostico.referencia} voltarão a ficar pendentes nos documentos respetivos.`)) return;
      await sendJson<DocumentoFinanceiro>(`/api/documentos-financeiros/${documento.id}/anular`, null);
      await loadTesouraria();
      await loadContaCorrente();
      await loadFinanceiros();
      const updated = await fetchJson<DocumentoFinanceiro>(`/api/documentos-financeiros/${documento.id}`);
      setSelectedFinanceiro(updated);
      setNotice(`${diagnostico.referencia} anulado. Os pendentes foram repostos.`);
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "Não foi possível anular o documento financeiro.");
    } finally {
      setLoading(false);
    }
  }

  async function openFinancialPdf(documento: DocumentoFinanceiro) {
    setLoading(true);
    setMessage(null);
    try {
      const response = await apiFetch(`/api/documentos-financeiros/${documento.id}/pdf`);
      if (!response.ok) throw new Error(await responseError(response));
      const url = URL.createObjectURL(await response.blob());
      window.open(url, "_blank", "noopener,noreferrer");
      window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "Não foi possível gerar o PDF do recibo.");
    } finally {
      setLoading(false);
    }
  }

  const totalPendenteConta = round6(sum(listPendentesTotals.map((item) => Number(item.valorPendente) || 0)));
  const totalAbertosConta = listPendentesTotals.reduce((total, item) => total + item.quantidadeAbertos, 0);
  const receiptCliente = selectedReceiptClient;
  const receiptPendentes = pendentes
    .filter((item) => !form.moedaId || item.moedaId === form.moedaId)
    .sort((a, b) => a.dataVencimento.localeCompare(b.dataVencimento) || a.dataDocumento.localeCompare(b.dataDocumento) || a.numeroDocumento - b.numeroDocumento || a.id - b.id);
  const clientCurrencies = form.clienteId ? [...new Set([...pendentes.map((item) => item.moedaId), ...(receiptCliente?.moedaId ? [receiptCliente.moedaId] : []), "EUR"])] : [];
  const receiptTarget = round6(Number(form.valorRecebido || 0));
  const allocatedLines = receiptPendentes
    .map((pendente) => ({ pendente, amount: round6(Number(allocations[pendente.id] || 0)) }))
    .filter((item) => item.amount > 0);
  const allocatedTotal = round6(sum(allocatedLines.map((item) => item.amount)));
  const totalPendenteCliente = round6(sum(receiptPendentes.map((pendente) => Number(pendente.valorPendente) || 0)));
  const difference = round6(receiptTarget - allocatedTotal);
  const availableSeries = series.filter((serie) => serie.tipoDocumentoId === form.tipoDocumentoId);
  const isRc = tipos.find((tipo) => tipo.id === form.tipoDocumentoId)?.codigoFiscal === "RC";
  const canIssueReceipt = !loading && !receiptSubmitting && !receiptPendentesLoading && !receiptPendentesError && !validateReceipt(form, receiptPendentes, allocations, isRc);
  const issueButtonLabel = receiptSubmitting ? "A emitir..." : "Emitir recebimento";
  const issuePdfButtonLabel = receiptSubmitting ? "A emitir..." : "Emitir e abrir PDF";
  const subtotalPendentes = summarizePendentes(listPendentes);

  useEffect(() => {
    setPendentesPage(0);
  }, [dueFilter, excludeSettled, search]);

  const selectedCliente = selectedFinanceiro ? clientes.find((cliente) => cliente.id === selectedFinanceiro.clienteId) ?? null : null;
  const selectedModo = selectedFinanceiro ? modos.find((modo) => modo.id === selectedFinanceiro.mPagamentoId) ?? null : null;
  const selectedAppliedTotal = selectedFinanceiro ? round6(sum((selectedFinanceiro.linhas ?? []).map((linha) => linha.valorALiquidar))) : 0;
  const selectedReceiptDifference = selectedFinanceiro ? round6(Number(selectedFinanceiro.valorPagamentoLiquido || 0) - sum((selectedFinanceiro.linhas ?? []).map(linha => linha.valorPagamentoLiquido))) : 0;
  const selectedReceiptStatus = selectedFinanceiro ? receiptStatusLabel(selectedFinanceiro) : "";
  const pendenteById = useMemo(() => new Map<number, { documentoComercialId: number }>([
    ...listPendentes.map((pendente) => [pendente.id, { documentoComercialId: pendente.documentoComercialId }] as const),
    ...(selectedFinanceiro?.linhas ?? [])
      .filter((linha) => linha.documentoComercialId != null)
      .map((linha) => [linha.pendenteId, { documentoComercialId: linha.documentoComercialId as number }] as const),
  ]), [listPendentes, selectedFinanceiro]);

  return <>
    {notice && <div className="fac-editor-message" role="status"><p>{notice}</p></div>}
    {message && <p className="fac-message">{message}</p>}
    {pendingReceipt && <div className="fac-editor-message" role="alert">{receiptConflict ? <><p>O pedido foi recusado: {receiptConflict.motivo}.</p>{receiptConflict.estado === "OUTRO_PEDIDO" && receiptConflict.recibo && <><p>A chave pertence a {financialReference(receiptConflict.recibo)}, de {formatMoney(receiptConflict.recibo.valorPagamentoLiquido)} {receiptConflict.recibo.moedaId}, cliente {receiptConflict.recibo.clienteId}, emitido em {datePt(receiptConflict.recibo.dataEmissao)} ({receiptConflict.recibo.anulado ? "anulado" : "activo"}). Confira esse recibo antes de prosseguir.</p><label><input type="checkbox" checked={receiptConflictAcknowledged} onChange={(event) => setReceiptConflictAcknowledged(event.target.checked)} /> Confirmei que este recibo não corresponde ao pagamento que pretendo registar.</label></>}{receiptConflict.estado === "NAO_REGISTADO" && <p>Não foi registado um recibo para este pedido. A chave foi encerrada e não pode ser usada para emitir.</p>}{receiptConflict.estado === "INDETERMINADO" && <p>Não foi possível verificar o recibo. Contacte o responsável; o pedido mantém-se bloqueado.</p>}{["NAO_REGISTADO", "OUTRO_PEDIDO"].includes(receiptConflict.estado) && <button className="fac-soft-button" disabled={receiptSubmitting || (receiptConflict.estado === "OUTRO_PEDIDO" && !receiptConflictAcknowledged)} onClick={() => void correctRejectedReceipt()} type="button">Corrigir pedido recusado</button>}</> : <><p>Há um pedido de recibo por confirmar. Recupera o resultado antes de iniciar outro recebimento.</p><button className="fac-soft-button" disabled={receiptSubmitting} onClick={() => void submitReceiptRequest(pendingReceipt)} type="button">Recuperar pedido de recibo</button></>}</div>}

    {!receiptOpen && !selectedFinanceiroId && <div className="tuuli-v2-page tuuli-receipts-page">
      <section className="tuuli-receipts-context" aria-label="Contexto de recebimentos">
        <div className="tuuli-metric">
          <span>Saldo em aberto</span>
          <strong>{formatMoney(totalPendenteConta)} EUR</strong>
          <small>{totalAbertosConta} pendentes no filtro atual</small>
        </div>
        <div className="tuuli-receipts-page-actions">
          <button className="fac-ghost-button tuuli-tool-action" disabled={loading} onClick={loadTesouraria} type="button">Atualizar</button>
          {canManageTreasury && <button className="fac-primary-button tuuli-primary-action" disabled={loading} onClick={openReceipt} ref={newReceiptButtonRef} type="button">Novo recebimento</button>}
        </div>
      </section>

      <section className="tuuli-receipts-section">
        <h2>Recebimentos emitidos</h2>
        <div className="tuuli-toolbar tuuli-receipts-toolbar tuuli-receipts-issued-toolbar">
          <div className="tuuli-receipts-date-filters">
            <label><span>Data inicial</span><input max={financeiroDateTo || undefined} onChange={(event) => { setFinanceirosPage(0); setFinanceiroDateFrom(event.target.value); }} type="date" value={financeiroDateFrom}/></label>
            <label><span>Data final</span><input min={financeiroDateFrom || undefined} onChange={(event) => { setFinanceirosPage(0); setFinanceiroDateTo(event.target.value); }} type="date" value={financeiroDateTo}/></label>
            <label className="tuuli-inline-control"><input checked={showAnnulledFinanceiros} onChange={(event) => { setFinanceirosPage(0); setShowAnnulledFinanceiros(event.target.checked); }} type="checkbox"/><span>Mostrar anulados</span></label>
          </div>
          <div className="tuuli-receipts-toolbar-actions"><span className="tuuli-meta">{financeirosTotalElements} {financeirosTotalElements === 1 ? "documento" : "documentos"}</span><button className="fac-ghost-button tuuli-tool-action" onClick={() => setFinanceiroColumnsOpen((current) => !current)} type="button">Colunas ({financeiroColumns.visibleColumns.length})</button></div>
        </div>
        <ColumnSelector columns={financeiroColumns.columns} open={financeiroColumnsOpen} onMove={financeiroColumns.moveColumn} onReset={financeiroColumns.resetColumns} onToggle={financeiroColumns.toggleColumn}/>
        <div aria-busy={financeirosLoading} className="tuuli-table-surface tuuli-receipts-table-surface"><table className="tuuli-table"><thead><tr>{financeiroColumns.visibleColumns.map((column) => <th className={receiptColumnClass(column.key)} key={column.key}>{column.label}</th>)}</tr></thead><tbody>{financeiros.map((documento) => <tr key={documento.id}>{financeiroColumns.visibleColumns.map((column) => <td className={receiptColumnClass(column.key)} key={column.key}>{financeiroColumnValue(documento, column.key, openFinancialDetail)}</td>)}</tr>)}{!financeirosLoading && financeiros.length === 0 && <tr><td colSpan={financeiroColumns.visibleColumns.length}>Sem documentos financeiros para mostrar neste período.</td></tr>}</tbody></table></div>
        {financeirosTotalPages > 1 && <div className="tuuli-pagination"><span>{financeirosTotalElements} {financeirosTotalElements === 1 ? "documento" : "documentos"}</span><Paginator first={financeirosPage * financeirosPageSize} onPageChange={(event) => { setFinanceirosPage(event.rows === financeirosPageSize ? event.page : 0); setFinanceirosPageSize(event.rows); }} rows={financeirosPageSize} rowsPerPageOptions={[20, 50]} totalRecords={financeirosTotalElements}/></div>}
      </section>

      <section className="tuuli-receipts-section tuuli-receipts-current-account">
        <h2>Conta corrente em aberto e liquidada</h2>
        <div className="tuuli-toolbar tuuli-receipts-toolbar tuuli-receipts-current-toolbar">
          <div className="tuuli-receipts-filter-group">
            <label className="tuuli-search"><i aria-hidden="true" className="pi pi-search"/><input onChange={(event) => setSearch(event.target.value)} placeholder="Pesquisar pendente, cliente ou estado" type="search" value={search}/></label>
            <select aria-label="Filtrar por vencimento" className="tuuli-receipts-select" onChange={(event) => setDueFilter(event.target.value as "all" | "overdue" | "not-overdue")} value={dueFilter}><option value="all">Vencidos e não vencidos</option><option value="overdue">Vencidos</option><option value="not-overdue">Não vencidos</option></select>
            <label className="tuuli-inline-control"><input checked={excludeSettled} onChange={(event) => setExcludeSettled(event.target.checked)} type="checkbox"/><span>Excluir totalmente liquidados</span></label>
          </div>
          <div className="tuuli-receipts-toolbar-actions">
            <div className="tuuli-receipts-export-actions"><button className="fac-ghost-button tuuli-tool-action" disabled={exportingPendentes !== null} onClick={() => exportPendentes("pdf")} type="button">{exportingPendentes === "pdf" ? "A gerar PDF..." : "Exportar PDF"}</button><button className="fac-ghost-button tuuli-tool-action" disabled={exportingPendentes !== null} onClick={() => exportPendentes("xlsx")} type="button">{exportingPendentes === "xlsx" ? "A gerar Excel..." : "Exportar Excel"}</button></div>
            <div className="tuuli-receipts-meta-actions"><span className="tuuli-meta">{listPendentesTotalElements} {listPendentesTotalElements === 1 ? "registo" : "registos"}</span><button className="fac-ghost-button tuuli-tool-action" onClick={() => setPendenteColumnsOpen((current) => !current)} type="button">Colunas ({pendenteColumns.visibleColumns.length})</button></div>
          </div>
        </div>
        {listPendentesError && <p className="fac-message" role="alert">{listPendentesError} <button className="fac-table-link" onClick={() => void loadContaCorrente()} type="button">Tentar novamente</button></p>}
        <ColumnSelector columns={pendenteColumns.columns} open={pendenteColumnsOpen} onMove={pendenteColumns.moveColumn} onReset={pendenteColumns.resetColumns} onToggle={pendenteColumns.toggleColumn}/>
        <div aria-busy={listPendentesLoading} className="tuuli-table-surface tuuli-receipts-table-surface"><table className="tuuli-table"><thead><tr>{pendenteColumns.visibleColumns.map((column) => <th className={pendingColumnClass(column.key)} key={column.key}>{column.label}</th>)}<th>Conta do cliente</th></tr></thead><tbody>{listPendentes.map((item) => <tr key={item.id}>{pendenteColumns.visibleColumns.map((column) => <td className={pendingColumnClass(column.key)} key={column.key}>{pendenteColumnValue(item, column.key)}</td>)}<td><button className="fac-table-link" onClick={() => setAccountClientId(item.clienteId)} type="button">Ver cliente {item.clienteId}</button></td></tr>)}{!listPendentesLoading && listPendentes.length === 0 && <tr><td colSpan={pendenteColumns.visibleColumns.length + 1}>Sem pendentes para mostrar.</td></tr>}</tbody></table></div>
        {listPendentesTotalElements > 0 && <div className="tuuli-receipts-summary"><PendingSummary label="Subtotal da página" values={subtotalPendentes}/><PendingSummary label="Total filtrado" values={listPendentesTotals.map((item) => [item.moedaId, { count: item.quantidade, original: item.valorDocumento, pending: item.valorPendente }] as [string, { count: number; original: number; pending: number }])}/></div>}
        {listPendentesTotalPages > 1 && <div className="tuuli-pagination"><span>{listPendentesTotalElements} {listPendentesTotalElements === 1 ? "registo" : "registos"}</span><Paginator first={pendentesPage * pendentesPageSize} onPageChange={(event) => { setPendentesPage(event.rows === pendentesPageSize ? event.page : 0); setPendentesPageSize(event.rows); }} rows={pendentesPageSize} rowsPerPageOptions={[20, 50]} totalRecords={listPendentesTotalElements}/></div>}
      </section>
      {accountClientId !== null && <section className="tuuli-receipts-section" aria-label="Conta do cliente">
        <h2>Facturas a receber do cliente {account?.clienteNome ?? accountClientId}</h2>
        {accountError && <p role="alert">{accountError} <button type="button" onClick={() => void loadClientAccount(accountClientId)}>Tentar novamente</button></p>}
        {!account && !accountError && <p role="status">A carregar conta do cliente...</p>}
        {account && <>
          {account.totais.map(total => <div key={total.moedaId}><p>Total em dívida: <strong>{formatMoney(total.valorPendente)} {total.moedaId}</strong></p><p>Crédito disponível: <strong>{formatMoney(total.creditoDisponivel)} {total.moedaId}</strong></p><p>Saldo líquido: <strong>{formatMoney(total.saldoLiquido)} {total.moedaId}</strong></p></div>)}
          {canManageTreasury && <AplicarRecebimentoConta key={accountClientId} clienteId={accountClientId} documentos={account.documentos} onApplied={() => { void loadClientAccount(accountClientId); void loadContaCorrente(); }}/>}
          {account.alertas.map((alerta, index) => <p role="alert" key={index}>{alerta}</p>)}
          {account.documentos.map(documento => <div key={documento.pendenteId}>
            <h3>{documento.tipoDocumentoId} {documento.serie}/{documento.numeroDocumento} — {documento.estado}</h3>
            <p>Original: {formatMoney(documento.valorDocumento)} {documento.moedaId} · Pendente: {formatMoney(documento.valorPendente)} {documento.moedaId}</p>
            {documento.movimentos.length === 0 ? <p>Sem recebimentos imputados.</p> : <ul>{documento.movimentos.map((movimento, index) => <li key={`${movimento.documentoFinanceiroId}-${index}`}><button className="fac-table-link" type="button" onClick={() => void openFinancialDetail({id: movimento.documentoFinanceiroId})}>{movimento.tipoDocumentoId} {movimento.serie}/{movimento.numeroDocumento}</button> — {datePt(movimento.dataEmissao)} — {movimento.anulado ? "Anulado" : "Activo"} — Imputado à dívida: {formatMoney(movimento.valorALiquidar)} {documento.moedaId} — Recebido: {formatMoney(movimento.valorLiquido)} {documento.moedaId} — Desconto: {formatMoney(movimento.descontoValor)} {documento.moedaId}{movimento.dataAplicacao && <> — Aplicado em: {dateTimePt(movimento.dataAplicacao)}</>}</li>)}</ul>}
          </div>)}
        </>}
      </section>}
    </div>}

    {!receiptOpen && selectedFinanceiroId && <section className="tuuli-v2-page tuuli-receipt-detail">
      <div className="tuuli-receipt-detail-heading">
        <div className="tuuli-receipt-detail-title">
          <div>
            <p className="tuuli-receipt-detail-kicker">Recibo</p>
            <h2 id="financial-detail-heading" tabIndex={-1}>{selectedFinanceiro ? financialReference(selectedFinanceiro) : "A carregar recebimento..."}</h2>
            {selectedFinanceiro && <p>Emitido em {datePt(selectedFinanceiro.dataEmissao)}</p>}
          </div>
          {selectedFinanceiro && <span aria-label={`Estado do recibo: ${selectedReceiptStatus}`} className={`tuuli-status ${selectedFinanceiro.anulado ? "tuuli-status-anulado" : "tuuli-status-ativo"}`}>{selectedReceiptStatus}</span>}
        </div>
        <div className="tuuli-receipt-detail-actions">
          <button className="fac-ghost-button tuuli-tool-action" onClick={closeFinancialDetail} type="button">Voltar à listagem</button>
          {selectedFinanceiro && hasPermission("DOCUMENTO_OBTER_PDF") && <button className="fac-ghost-button tuuli-tool-action" disabled={loading || detailLoading} onClick={() => openFinancialPdf(selectedFinanceiro)} type="button">Abrir PDF</button>}
          {selectedFinanceiro && canAnnul && !selectedFinanceiro.anulado && <button className="fac-link-danger tuuli-receipt-danger-action" disabled={loading || detailLoading} onClick={() => annulFinancial(selectedFinanceiro)} type="button">Anular recibo</button>}
        </div>
      </div>
      {detailLoading && <p className="fac-muted">A carregar detalhe do recibo...</p>}
      {selectedFinanceiro && <>
        <section className="tuuli-receipt-detail-section">
          <h3>Identificação</h3>
          <dl className="tuuli-receipt-identification">
            <div><dt>Cliente</dt><dd>{selectedCliente ? selectedCliente.nome : selectedFinanceiro.clienteId}</dd></div>
            {selectedCliente?.nif && <div><dt>NIF</dt><dd>{selectedCliente.nif}</dd></div>}
            <div><dt>Tipo</dt><dd>{selectedFinanceiro.tipoDocumentoId}</dd></div>
            <div><dt>Série</dt><dd>{selectedFinanceiro.serie}</dd></div>
            <div><dt>Data de emissão</dt><dd>{datePt(selectedFinanceiro.dataEmissao)}</dd></div>
            {selectedFinanceiro.tipoDocumentoCodigoFiscal === "RC" && <div><dt>Data Valor</dt><dd>{selectedFinanceiro.dataValor ? datePt(selectedFinanceiro.dataValor) : "Não registada"}</dd></div>}
            <div><dt>Moeda</dt><dd>{selectedFinanceiro.moedaId}</dd></div>
            <div><dt>Modo de pagamento</dt><dd>{selectedModo?.nome ?? selectedFinanceiro.mPagamentoId}</dd></div>
            <div><dt>Emissor</dt><dd>{selectedFinanceiro.emissorId}</dd></div>
            <div><dt>Operação</dt><dd>{dateTimePt(selectedFinanceiro.dataHoraOperacao)}</dd></div>
          </dl>
        </section>
        <section className="tuuli-receipt-detail-section">
          <h3>Resumo financeiro</h3>
          <div className="tuuli-receipt-financial-summary" aria-label="Resumo financeiro do recibo">
            <div><span>Valor recebido</span><strong>{formatMoney(selectedFinanceiro.valorPagamentoLiquido)} {selectedFinanceiro.moedaId}</strong></div>
            <div><span>Distribuído</span><strong>{formatMoney(selectedAppliedTotal)} {selectedFinanceiro.moedaId}</strong></div>
            <div><span>{selectedReceiptDifference > 0 ? "Recebido por conta" : "Diferença"}</span><strong>{formatMoney(selectedReceiptDifference)} {selectedFinanceiro.moedaId}</strong></div>
            <div><span>Estado</span><strong className={selectedFinanceiro.anulado ? "tuuli-status-anulado" : "tuuli-status-ativo"}>{selectedReceiptStatus}</strong></div>
          </div>
        </section>
        <section className="tuuli-receipt-detail-section tuuli-receipt-lines">
          <div className="tuuli-receipt-lines-heading"><div><p>Documentos liquidados</p><h3>Documentos comerciais associados</h3></div><span className="tuuli-meta">{selectedFinanceiro.linhas?.length ?? 0} linhas</span></div>
          <div className="tuuli-table-surface tuuli-receipt-lines-table">
            <table className="tuuli-table"><thead><tr><th className="tuuli-cell-primary">Documento</th><th className="tuuli-cell-secondary">Emissão</th><th className="tuuli-cell-secondary">Vencimento</th><th className="tuuli-cell-numeric tuuli-cell-secondary">Valor original</th><th className="tuuli-cell-numeric tuuli-cell-secondary">Saldo anterior</th><th className="tuuli-cell-numeric tuuli-cell-primary">Valor liquidado</th><th className="tuuli-cell-numeric tuuli-cell-primary">Saldo posterior</th></tr></thead><tbody>{(selectedFinanceiro.linhas ?? []).map((linha) => { const documentoComercialId = pendenteById.get(linha.pendenteId)?.documentoComercialId; return <tr key={linha.id}><td className="tuuli-cell-primary">{documentoComercialId ? <button className="fac-table-link tuuli-receipt-link" onClick={() => navigate(`/documentos/${documentoComercialId}`)} onKeyDown={(event) => { if (event.key === "Enter" || event.key === " ") { event.preventDefault(); navigate(`/documentos/${documentoComercialId}`); } }} type="button">{lineReference(linha)}</button> : lineReference(linha)}</td><td className="tuuli-cell-secondary">{datePt(linha.dataDocumento)}</td><td className="tuuli-cell-secondary">{datePt(linha.dataVencimento)}</td><td className="tuuli-cell-numeric tuuli-cell-secondary">{formatMoney(linha.valorDocumento)} {linha.moedaId}</td><td className="tuuli-cell-numeric tuuli-cell-secondary">{formatMoney(linha.valorPendenteAntes)} {linha.moedaId}</td><td className="tuuli-cell-numeric tuuli-cell-primary">{formatMoney(linha.valorALiquidar)} {linha.moedaId}</td><td className="tuuli-cell-numeric tuuli-cell-primary">{formatMoney(linha.novoValorPendente)} {linha.moedaId}</td></tr>; })}{(!selectedFinanceiro.linhas || selectedFinanceiro.linhas.length === 0) && <tr><td colSpan={7}>Sem documentos liquidados.</td></tr>}</tbody></table>
          </div>
        </section>
        {selectedFinanceiro.observacoes && <section className="tuuli-receipt-detail-section"><h3>Observações</h3><p className="tuuli-receipt-observations">{selectedFinanceiro.observacoes}</p></section>}
      </>}
    </section>}

    {receiptOpen && <section aria-label="Novo recebimento" className="tuuli-v2-page tuuli-receipt-workspace" onKeyDown={handleReceiptKeyDown} ref={receiptEditorRef}>
      <div className="tuuli-receipt-workspace-heading"><div><p>Novo documento financeiro</p><h2>Distribuir recebimento</h2></div><div className="tuuli-receipt-workspace-actions"><button className="fac-ghost-button tuuli-tool-action" disabled={loading || receiptSubmitting} onClick={backToReceiptList} type="button">Voltar à listagem</button><button className="fac-primary-button tuuli-primary-action" disabled={!canIssueReceipt} onClick={() => issueReceipt("DETAIL")} type="button">{issueButtonLabel}</button><button className="fac-ghost-button tuuli-tool-action" disabled={!canIssueReceipt} onClick={() => issueReceipt("PDF")} type="button">{issuePdfButtonLabel}</button></div></div>
      <div className="fac-form-grid tuuli-receipt-workspace-fields">
        <EntityLookupField<Cliente>
          autoFocusRequest={clientFocusRequest}
          columns={CLIENT_LOOKUP_COLUMNS}
          dataKey="id"
          emptyMessage={clientLookupTotal === 0 ? "Sem clientes activos para seleccionar." : "Sem clientes correspondentes nesta página."}
          label="Cliente"
          loading={clientLookupLoading}
          onClear={() => selectClient("")}
          onQueryChange={setClientSearch}
          onSelect={(cliente) => selectClient(String(cliente.id))}
          openDialogOnF2
          optionLabel={(cliente) => `${cliente.id} · ${cliente.nome}`}
          optionMeta={(cliente) => cliente.nif ? `NIF ${cliente.nif}` : ""}
          placeholder="Pesquisar cliente"
          preferenceKey="fac.lookup.recebimentos.clientes"
          remoteSearch
          searchFields={CLIENT_SEARCH_FIELDS}
          selection={receiptCliente}
          showAllSuggestionsOnEmptyQuery
          title="Selecionar cliente"
          value={clientes}
          valueLabel={receiptCliente ? `${receiptCliente.id} · ${receiptCliente.nome}` : undefined}
        />
        {clientLookupError && <div className="fac-field-error" role="alert">{clientLookupError} <button className="fac-table-link" onClick={() => void loadReceiptClients(clientSearch)} type="button">Tentar novamente</button></div>}
        <Field label="Moeda"><select data-receipt-currency disabled={!form.clienteId || clientCurrencies.length <= 1} onChange={(event) => { setForm((current) => ({ ...current, moedaId: event.target.value, valorRecebido: "" })); setAllocations({}); setManualReceiptValue(false); requestAnimationFrame(() => receiptEditorRef.current?.querySelector<HTMLElement>("[data-receipt-value]")?.focus()); }} value={form.moedaId}><option value="">Selecionar moeda</option>{clientCurrencies.map((moeda) => <option key={moeda} value={moeda}>{moeda}</option>)}</select></Field>
        <Field label="Valor recebido"><input data-receipt-value disabled={!form.moedaId} min="0.000001" onChange={(event) => { const value = event.target.value; setForm((current) => ({ ...current, valorRecebido: value })); setAllocations({}); setManualReceiptValue(value !== ""); }} step="0.000001" type="number" value={form.valorRecebido}/></Field>
        <Field label="Modo de pagamento"><select onChange={(event) => setForm((current) => ({ ...current, mPagamentoId: event.target.value }))} value={form.mPagamentoId}><option value="">Confirmar modo</option>{modos.map((modo) => <option key={modo.id} value={modo.id}>{modo.nome}</option>)}</select></Field>
        <Field label="Tipo de documento"><select onChange={(event) => { const tipoDocumentoId = event.target.value; setForm((current) => ({ ...current, tipoDocumentoId, serie: series.find((item) => item.tipoDocumentoId === tipoDocumentoId)?.serie ?? "" })); }} value={form.tipoDocumentoId}><option value="">Selecionar</option>{tipos.map((tipo) => <option key={tipo.id} value={tipo.id}>{tipo.id} - {tipo.descricao}</option>)}</select></Field>
        <Field label="Série"><select onChange={(event) => setForm((current) => ({ ...current, serie: event.target.value }))} value={form.serie}><option value="">Selecionar</option>{availableSeries.map((serie) => <option key={`${serie.tipoDocumentoId}-${serie.serie}`} value={serie.serie}>{serie.serie} - {serie.nome}</option>)}</select></Field>
        <Field label="Data de emissão"><input onChange={(event) => setForm((current) => ({ ...current, dataEmissao: event.target.value }))} type="date" value={form.dataEmissao}/></Field>
        {isRc && <label><input type="checkbox" checked={form.differentValueDate} onChange={(event) => setForm((current) => ({ ...current, differentValueDate: event.target.checked, dataValor: current.dataEmissao }))}/> Data valor diferente da data de emissão</label>}
        {isRc && form.differentValueDate && <Field label="Data Valor"><input type="date" max={form.dataEmissao} value={form.dataValor} onChange={(event) => setForm((current) => ({ ...current, dataValor: event.target.value }))}/></Field>}
        {receiptValueDateError(form, receiptPendentes, allocations, isRc) && <p role="alert">{receiptValueDateError(form, receiptPendentes, allocations, isRc)}</p>}
        <Field label="Emissor"><input disabled value={getAuthSession()?.nome ?? "Utilizador autenticado"}/></Field>
      </div>

      <div className="tuuli-receipt-workspace-summary"><div><span>Total pendente do cliente</span><strong>{formatMoney(totalPendenteCliente)} {form.moedaId || "EUR"}</strong></div><div><span>Valor recebido</span><strong>{formatMoney(receiptTarget)} {form.moedaId}</strong></div><div><span>Distribuído</span><strong>{formatMoney(allocatedTotal)} {form.moedaId}</strong></div><div className={difference === 0 ? "balanced" : "unbalanced"}><span>{difference > 0 ? "Por conta" : "Diferença"}</span><strong>{formatMoney(difference)} {form.moedaId}</strong></div></div>
      <div className="tuuli-receipt-distribution-heading"><div><p>Documentos pendentes</p><h3>Distribuição do recebimento</h3></div><div className="tuuli-receipt-distribution-tools"><button className="fac-ghost-button tuuli-tool-action" disabled={!form.valorRecebido || !form.moedaId} onClick={distributeReceipt} type="button">Distribuir por antiguidade</button><button className="fac-ghost-button tuuli-tool-action" disabled={allocatedTotal === 0} onClick={clearAllocations} type="button">Limpar distribuição</button></div></div>

      {!form.clienteId && <p className="fac-muted">Seleciona um cliente para carregar os documentos pendentes.</p>}
      {form.clienteId && receiptPendentesLoading && <p className="fac-muted" role="status">A carregar documentos pendentes...</p>}
      {form.clienteId && receiptPendentesError && <p className="fac-message" role="alert">{receiptPendentesError} <button className="fac-table-link" onClick={() => receiptCliente && void loadClientPendentes(receiptCliente, true)} type="button">Tentar novamente</button></p>}

      <div className="tuuli-table-surface tuuli-receipt-allocation-surface"><table className="tuuli-table fac-allocation-table"><thead><tr><th>Documento</th><th>Emissão</th><th>Vencimento</th><th>Valor original</th><th>Pendente antes</th><th>Valor a liquidar</th><th>Novo pendente</th></tr></thead><tbody>
        {receiptPendentes.map((pendente) => { const amount = round6(Number(allocations[pendente.id] || 0)); return <tr aria-label={`${referencia(pendente)}: clicar para atribuir ou limpar o valor a liquidar`} className={`fac-allocation-row ${amount > 0 ? "allocated" : ""}`} key={pendente.id} onClick={(event) => { if (!(event.target as HTMLElement).closest("input, button, select, textarea")) toggleAllocation(pendente); }}><td className="tuuli-cell-primary">{referencia(pendente)}</td><td className="tuuli-cell-secondary">{datePt(pendente.dataDocumento)}</td><td className="tuuli-cell-secondary">{datePt(pendente.dataVencimento)}</td><td className="tuuli-cell-numeric tuuli-cell-secondary">{formatMoney(pendente.valorDocumento)} {pendente.moedaId}</td><td className="tuuli-cell-numeric tuuli-cell-secondary">{formatMoney(pendente.valorPendente)} {pendente.moedaId}</td><td className="tuuli-cell-numeric tuuli-cell-primary"><input aria-label={`Valor a liquidar de ${referencia(pendente)}`} className="tuuli-allocation-input" max={pendente.valorPendente} min="0" onChange={(event) => changeAllocation(pendente, event.target.value)} onKeyDown={(event) => handleAllocationInputKeyDown(event, pendente)} step="0.000001" type="number" value={allocations[pendente.id] ?? ""}/></td><td className="tuuli-cell-numeric tuuli-cell-primary">{formatMoney(round6(pendente.valorPendente - amount))} {pendente.moedaId}</td></tr>; })}
        {form.clienteId && !receiptPendentesLoading && !receiptPendentesError && receiptPendentes.length === 0 && <tr><td colSpan={7}>{form.moedaId ? "Este cliente não tem pendentes em aberto nesta moeda." : "Este cliente já não tem pendentes em aberto."}</td></tr>}
      </tbody></table></div>

      <div className="tuuli-receipt-workspace-notes"><Field label="Observações"><textarea maxLength={250} onChange={(event) => setForm((current) => ({ ...current, observacoes: event.target.value }))} value={form.observacoes}/></Field></div>
      <p className="tuuli-receipt-workspace-guidance">O recibo só pode ser emitido quando o valor recebido estiver totalmente distribuído pelos pendentes.</p>
    </section>}

  </>;
}

function emptyReceiptForm(): ReceiptForm { return { clienteId: "", moedaId: "", tipoDocumentoId: "", serie: "", dataEmissao: todayIso(), differentValueDate: false, dataValor: todayIso(), valorRecebido: "", mPagamentoId: "", emissorId: getAuthSession()?.codigo ?? "", observacoes: "" }; }
function receiptFormKey(form: ReceiptForm) { return JSON.stringify({ clienteId: form.clienteId, moedaId: form.moedaId, tipoDocumentoId: form.tipoDocumentoId, serie: form.serie, dataEmissao: form.dataEmissao, dataValor: form.differentValueDate ? form.dataValor : form.dataEmissao, valorRecebido: form.valorRecebido, mPagamentoId: form.mPagamentoId, observacoes: form.observacoes.trim() }); }
function openPendentesForClient(pendentes: Pendente[], clienteId: number) { return clienteId ? pendentes.filter((item) => item.clienteId === clienteId && Number(item.valorPendente) > 0) : []; }
function summarizePendentes(items: Pendente[]) { const byCurrency = new Map<string, { count: number; original: number; pending: number }>(); items.forEach((item) => { const current = byCurrency.get(item.moedaId) ?? { count: 0, original: 0, pending: 0 }; current.count += 1; current.original += Number(item.valorDocumento); current.pending += Number(item.valorPendente); byCurrency.set(item.moedaId, current); }); return Array.from(byCurrency.entries()); }
function PendingSummary({ label, values }: { label: string; values: Array<[string, { count: number; original: number; pending: number }]> }) { return <section><h3>{label}</h3>{values.map(([currency, totals]) => <div className="tuuli-receipts-summary-row" key={currency}><span>{totals.count} {totals.count === 1 ? "registo" : "registos"} · {currency}</span><dl><div><dt>Original</dt><dd>{formatMoney(totals.original)} {currency}</dd></div><div><dt>Pendente</dt><dd>{formatMoney(totals.pending)} {currency}</dd></div></dl></div>)}</section>; }
function validPaymentMode(modos: MPagamento[], mPagamentoId?: string | null) { return mPagamentoId && modos.some((modo) => modo.id === mPagamentoId) ? mPagamentoId : ""; }
function receiptValueDateError(form: ReceiptForm, pendentes: Pendente[], allocations: Allocations, isRc: boolean): string | null {
  if (!isRc) return null;
  const valueDate = form.differentValueDate ? form.dataValor : form.dataEmissao;
  if (!valueDate || valueDate > form.dataEmissao) return "Data Valor não pode ser posterior à emissão do recibo.";
  if (pendentes.some((p) => Number(allocations[p.id] || 0) > 0 && valueDate < p.dataDocumento)) return "Data Valor não pode ser anterior à emissão de qualquer documento liquidado.";
  return null;
}
type CreditoConta = { reciboId: number; documento: string; moeda: string; disponivel: number };
type PedidoConta = { id: string; reciboId: number; pendenteId: number; valor: number };
function AplicarRecebimentoConta({clienteId, documentos, onApplied}: {clienteId:number; documentos:ClientAccount["documentos"]; onApplied:()=>void}) {
  const key = `tuuli:aplicacao-conta:${getAuthSession()?.codigo ?? "sem-utilizador"}:${clienteId}`;
  const [creditos, setCreditos] = useState<CreditoConta[]>([]);
  const [recibo, setRecibo] = useState(""); const [pendente, setPendente] = useState(""); const [valor, setValor] = useState("");
  const [pedidoCorrompido] = useState(() => {
    try {
      const raw=localStorage.getItem(key); if (!raw) return false;
      const value=JSON.parse(raw) as Partial<PedidoConta>;
      return !value || typeof value.id !== "string" || !Number.isInteger(value.reciboId) || !Number.isInteger(value.pendenteId) || typeof value.valor !== "number" || value.valor <= 0;
    } catch { return true; }
  });
  const [pedido, setPedido] = useState<PedidoConta | null>(() => { try { return JSON.parse(localStorage.getItem(key) || "null") as PedidoConta | null; } catch { return null; } });
  const [busy, setBusy] = useState(false); const [erro, setErro] = useState<string | null>(null);
  async function carregar() { setCreditos(await fetchJson<CreditoConta[]>(`/api/recebimentos-por-conta/clientes/${clienteId}`)); }
  useEffect(() => { void carregar().catch(() => setErro("Não foi possível consultar os recebimentos por conta.")); }, [clienteId]);
  async function enviar() {
    if (busy) return;
    let tentativa=pedido;
    if (!tentativa) {
      const n=Number(valor.replace(",","."));
      if (!recibo || !pendente || !Number.isFinite(n) || n<=0 || Math.abs(n*100-Math.round(n*100))>1e-8) { setErro("Selecciona o recibo, a factura e um valor em cêntimos."); return; }
      if (!window.confirm(`Aplicar ${formatMoney(n)} EUR do recebimento por conta à factura seleccionada?`)) return;
      tentativa={id:crypto.randomUUID(),reciboId:Number(recibo),pendenteId:Number(pendente),valor:n};
      try { localStorage.setItem(key,JSON.stringify(tentativa)); } catch { setErro("Não foi possível guardar a referência da aplicação."); return; }
      setPedido(tentativa);
    }
    setBusy(true);setErro(null);
    try {
      const res=await apiFetch("/api/recebimentos-por-conta/aplicacoes",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(tentativa)});
      if (!res.ok) {
        const mensagem=await responseError(res);
        if ([400,404,422].includes(res.status)) { localStorage.removeItem(key); setPedido(null); }
        throw new Error(mensagem);
      }
      localStorage.removeItem(key);setPedido(null);setRecibo("");setPendente("");setValor("");
      await carregar();onApplied();
    } catch (e) { setErro(e instanceof Error ? e.message : "Não foi possível confirmar a aplicação."); }
    finally { setBusy(false); }
  }
  if (pedidoCorrompido) return <section aria-label="Recebimentos por conta"><p role="alert">Não foi possível verificar a aplicação guardada. Contacte o responsável antes de iniciar outra aplicação.</p></section>;
  if (!creditos.length && !pedido && !erro) return null;
  return <section aria-label="Recebimentos por conta"><h3>Recebimentos por conta</h3>
    {erro && <p role="alert">{erro}</p>}
    {pedido && <p>Resultado por confirmar. Repita a confirmação para recuperar a mesma aplicação.</p>}
    {!pedido && <><label>Recibo <select value={recibo} onChange={e=>setRecibo(e.target.value)}><option value="">Seleccionar recibo</option>{creditos.map(c=><option key={c.reciboId} value={c.reciboId}>{c.documento} — {formatMoney(c.disponivel)} {c.moeda}</option>)}</select></label>
      <label>Factura <select value={pendente} onChange={e=>setPendente(e.target.value)}><option value="">Seleccionar factura</option>{documentos.filter(d=>d.valorPendente>0).map(d=><option key={d.pendenteId} value={d.pendenteId}>{d.tipoDocumentoId} {d.serie}/{d.numeroDocumento} — {formatMoney(d.valorPendente)} {d.moedaId}</option>)}</select></label>
      <label>Valor a aplicar <input inputMode="decimal" value={valor} onChange={e=>setValor(e.target.value)}/></label></>}
    <button type="button" disabled={busy} onClick={()=>void enviar()}>{pedido ? "Confirmar resultado" : "Aplicar recebimento"}</button></section>;
}
function validateReceipt(form: ReceiptForm, pendentes: Pendente[], allocations: Allocations, isRc: boolean) { if (!form.clienteId) return "Seleciona o cliente."; if (!form.moedaId) return "Seleciona a moeda."; if (!form.tipoDocumentoId) return "Seleciona o tipo de documento financeiro."; if (!form.serie) return "Seleciona a série."; if (!form.dataEmissao) return "A data de emissão é obrigatória."; const dateError = receiptValueDateError(form, pendentes, allocations, isRc); if (dateError) return dateError; if (!form.mPagamentoId) return "Confirma o modo de pagamento."; const target = round6(Number(form.valorRecebido)); if (!Number.isFinite(target) || target <= 0) return "O valor recebido deve ser positivo."; const total = round6(sum(pendentes.map((item) => Number(allocations[item.id] || 0)))); if (total > target) return "A distribuição não pode exceder o valor recebido."; if (target > total && (!isRc || form.moedaId !== "EUR")) return "O recebimento por conta está disponível apenas para recibos em euros."; if (target > total && (Math.abs(target * 100 - Math.round(target * 100)) > 1e-8 || Math.abs(total * 100 - Math.round(total * 100)) > 1e-8)) return "O recebimento por conta exige valores em cêntimos exactos."; return null; }
function estado(item: Pendente) { if (Number(item.valorPendente) <= 0) return "LIQUIDADO"; if (item.dataVencimento < todayIso()) return "VENCIDO"; if (Number(item.valorPendente) < Number(item.valorDocumento)) return "PARCIAL"; return "ABERTO"; }
function referencia(item: Pendente) { return `${item.tipoDocumentoId} ${item.serieDocumento}/${item.numeroDocumento}`; }
function pendenteColumnValue(item: Pendente, key: string) { switch (key) { case "documento": return referencia(item); case "cliente": return item.clienteId; case "emissao": return datePt(item.dataDocumento); case "vencimento": return datePt(item.dataVencimento); case "moeda": return item.moedaId; case "original": return `${formatMoney(item.valorDocumento)} ${item.moedaId}`; case "pendente": return `${formatMoney(item.valorPendente)} ${item.moedaId}`; case "estado": return <span className={`fac-status tuuli-status-${estado(item).toLowerCase()}`}>{estado(item)}</span>; default: return "-"; } }
function financeiroColumnValue(documento: DocumentoFinanceiroResumo, key: string, onOpen: (documento: Pick<DocumentoFinanceiro, "id">) => void) { switch (key) { case "documento": return <button className="fac-table-link tuuli-receipt-link" onClick={() => onOpen(documento)} type="button">{financialReference(documento)}</button>; case "cliente": return documento.clienteId; case "data": return datePt(documento.dataEmissao); case "modo": return documento.mPagamentoId; case "moeda": return documento.moedaId; case "liquido": return `${formatMoney(documento.valorPagamentoLiquido)} ${documento.moedaId}`; case "emissor": return documento.emissorId; case "estado": return <span className={`fac-status ${documento.anulado ? "tuuli-status-anulado" : "tuuli-status-ativo"}`}>{documento.anulado ? "ANULADO" : "EMITIDO"}</span>; default: return "-"; } }
function receiptColumnClass(key: string) { return [key === "documento" || key === "liquido" ? "tuuli-cell-primary" : "tuuli-cell-secondary", key === "liquido" ? "tuuli-cell-numeric" : ""].filter(Boolean).join(" "); }
function pendingColumnClass(key: string) { return [key === "documento" || key === "original" || key === "pendente" ? "tuuli-cell-primary" : "tuuli-cell-secondary", key === "original" || key === "pendente" ? "tuuli-cell-numeric" : ""].filter(Boolean).join(" "); }
function financialReference(documento: Pick<DocumentoFinanceiro, "tipoDocumentoId" | "serie" | "numeroDocumento">) { return `${documento.tipoDocumentoId} ${documento.serie}/${documento.numeroDocumento}`; }
function receiptStatusLabel(documento: DocumentoFinanceiro) { return documento.anulado ? "Anulado" : "Emitido"; }
function lineReference(linha: LinhaFinanceira) { return `${linha.tipoDocumentoId} ${linha.serieDocumento}/${linha.numeroDocumento}`; }
function datePt(value: string) { return value ? value.split("-").reverse().join("/") : "-"; }
function dateTimePt(value?: string | null) { return value ? new Date(value).toLocaleString("pt-PT") : "-"; }
function sum(values: number[]) { return values.reduce((total, value) => total + Number(value || 0), 0); }
function round6(value: number) { return Math.round((value + Number.EPSILON) * 1_000_000) / 1_000_000; }
function todayIso() { const now = new Date(); const local = new Date(now.getTime() - now.getTimezoneOffset() * 60000); return local.toISOString().slice(0, 10); }
function currentYearStartIso() { return `${todayIso().slice(0, 4)}-01-01`; }
function blankToNull(value: string) { return value.trim() || null; }
function filenameFromDisposition(disposition: string | null) { return disposition?.match(/filename="?([^";]+)"?/i)?.[1] ?? null; }
function Field({ children, label }: { children: React.ReactNode; label: string }) { return <label className="fac-field"><span>{label}</span>{children}</label>; }
async function fetchJson<T>(url: string): Promise<T> { const response = await apiFetch(url); if (!response.ok) throw new Error(await responseError(response)); return response.json(); }
async function sendJson<T>(url: string, body: unknown): Promise<T> { const response = await apiFetch(url, { method: "POST", headers: { "Content-Type": "application/json" }, body: body == null ? undefined : JSON.stringify(body) }); if (!response.ok) throw new Error(await responseError(response)); return response.json(); }
async function responseError(response: Response) { try { const payload = await response.json(); return payload.message || payload.error || `Erro HTTP ${response.status}`; } catch { return `Erro HTTP ${response.status}`; } }
