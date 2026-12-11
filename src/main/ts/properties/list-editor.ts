/** The dialog for editing many-valued properties, like EMF's FeatureEditorDialog. */
import type { SlDialog, SlInput } from "@shoelace-style/shoelace";
import { api } from "../api/java";
import type { ListProperty } from "../api/types";
import { afterCommand } from "../commands";
import { $, escapeHtml } from "../util/dom";
import { error } from "../util/notify";

interface ListItem {
  label: string;
  /** For choices, the index in row.choices; for data values, the value as text. */
  value: string;
}

interface ListEdit {
  key: string;
  row: ListProperty;
  items: ListItem[];
  withChoices: boolean;
}

let listEdit: ListEdit | null = null;

const choicesList = () => $<HTMLSelectElement>("list-choices");
const itemsList = () => $<HTMLSelectElement>("list-items");
const selectedIndices = (select: HTMLSelectElement) => [...select.selectedOptions].map((o) => Number(o.value));

export function openListEditor(key: string, row: ListProperty): void {
  const withChoices = !!row.choices;
  const items = withChoices
    ? (row.selected ?? []).map((i) => ({ label: row.choices![i]?.label ?? "", value: String(i) }))
    : (row.values ?? []).map((v, i) => ({ label: row.items[i].label, value: v }));
  listEdit = { key, row, items, withChoices };
  const dialog = $<SlDialog>("list-dialog");
  dialog.label = row.name;
  choicesList().hidden = !withChoices;
  $("list-filter").hidden = !withChoices;
  $("list-value-entry").hidden = withChoices;
  document.querySelector("#list-source .list-column-title")!.textContent = withChoices ? "Choices" : "Value";
  $<SlInput>("list-filter").value = "";
  $<SlInput>("list-value").value = "";
  renderChoices();
  renderItems();
  dialog.show();
}

function edit(): ListEdit {
  if (!listEdit) throw new Error("The list editor is not open");
  return listEdit;
}

/** The choices not yet in the list (if values are unique) that match the filter. */
function renderChoices(): void {
  const { row, items, withChoices } = edit();
  if (!withChoices) return;
  const filter = $<SlInput>("list-filter").value.trim().toLowerCase();
  const used = new Set(items.map((i) => i.value));
  choicesList().innerHTML = row.choices!
    .map((c, i) => ({ ...c, i }))
    .filter((c) => c.label !== "" || c.icon)
    .filter((c) => !row.unique || !used.has(String(c.i)))
    .filter((c) => !filter || c.label.toLowerCase().includes(filter))
    .map((c) => `<option value="${c.i}">${escapeHtml(c.label)}</option>`)
    .join("");
}

function renderItems(selected: number[] = []): void {
  itemsList().innerHTML = edit().items
    .map((item, i) => `<option value="${i}"${selected.includes(i) ? " selected" : ""}>${escapeHtml(item.label)}</option>`)
    .join("");
}

function add(): void {
  const e = edit();
  if (e.withChoices) {
    for (const i of selectedIndices(choicesList())) e.items.push({ label: e.row.choices![i].label, value: String(i) });
    renderChoices();
    renderItems();
    return;
  }
  const input = $<SlInput>("list-value");
  const value = input.value;
  if (value === "") return;
  if (e.row.unique && e.items.some((i) => i.value === value)) {
    error(`'${value}' is already in the list.`);
    return;
  }
  e.items.push({ label: value, value });
  input.value = "";
  renderItems([e.items.length - 1]);
  input.focus();
}

function removeSelected(): void {
  const e = edit();
  const chosen = new Set(selectedIndices(itemsList()));
  e.items = e.items.filter((_, i) => !chosen.has(i));
  renderChoices();
  renderItems();
}

function move(delta: -1 | 1): void {
  const chosen = selectedIndices(itemsList()).sort((a, b) => a - b);
  if (!chosen.length) return;
  const items = edit().items;
  if (delta < 0 && chosen[0] === 0) return;
  if (delta > 0 && chosen[chosen.length - 1] === items.length - 1) return;
  const order = delta < 0 ? chosen : [...chosen].reverse();
  for (const i of order) [items[i], items[i + delta]] = [items[i + delta], items[i]];
  renderItems(chosen.map((i) => i + delta));
}

function apply(): void {
  const { key, row, items } = edit();
  const result = api.setList(key, row.id, items.map((i) => i.value));
  if (!result.ok) {
    error(result.error);
    return;
  }
  $<SlDialog>("list-dialog").hide();
  afterCommand(result, `Set ${row.name}`);
}

export function setupListEditor(): void {
  $("list-add").addEventListener("click", add);
  $("list-remove").addEventListener("click", removeSelected);
  $("list-up").addEventListener("click", () => move(-1));
  $("list-down").addEventListener("click", () => move(1));
  choicesList().addEventListener("dblclick", add);
  itemsList().addEventListener("dblclick", removeSelected);
  $("list-filter").addEventListener("sl-input", renderChoices);
  $("list-value").addEventListener("keydown", (e) => {
    if (e.key === "Enter") {
      e.preventDefault();
      add();
    }
  });
  $("list-cancel").addEventListener("click", () => $<SlDialog>("list-dialog").hide());
  $("list-ok").addEventListener("click", apply);
}
