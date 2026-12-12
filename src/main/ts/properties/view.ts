/** The properties view: the selected object's properties, as in EMF's property sheet, grouped by category. */
import type { SlIconButton, SlInput } from "@shoelace-style/shoelace";
import { refreshXmi } from "../xmi-view";
import { api } from "../api/java";
import type { PropertyRow } from "../api/types";
import { afterCommand } from "../commands";
import { editor } from "../state";
import { $, escapeHtml } from "../util/dom";
import { iconHtml } from "../util/icons";
import { propertyEditor } from "./editors";

/** Shows the properties of the object with the key, or a hint if there is none. */
export function showProperties(key: string | null): void {
  editor.propertiesKey = key;
  renderProperties(key);
  // The XMI view follows the selection, and changes to the model, which are always followed by this
  refreshXmi(key);
}

function renderProperties(key: string | null): void {
  const container = $("properties");
  if (!key) {
    container.innerHTML = `<div class="properties-empty">Select an object to see its properties.</div>`;
    return;
  }
  const props = api.properties(key);
  const filter = $<SlInput>("property-filter").value.trim().toLowerCase();
  const rows = props.rows.filter((r) => !filter || r.name.toLowerCase().includes(filter));
  const header = `<div class="properties-title">${iconHtml(props.icon)}<span>${escapeHtml(props.title)}</span></div>`;
  if (!props.rows.length) {
    container.innerHTML = header + `<div class="properties-empty">This object has no properties.</div>`;
    return;
  }
  // Group by category, as EMF's property sheet does when categories are given
  const groups = new Map<string, PropertyRow[]>();
  for (const row of rows) {
    const category = row.category || "";
    if (!groups.has(category)) groups.set(category, []);
    groups.get(category)!.push(row);
  }
  const table = document.createElement("table");
  table.className = "property-table";
  table.innerHTML = `<colgroup><col class="name-col"><col></colgroup>`;
  const tbody = document.createElement("tbody");
  table.append(tbody);
  const categories = [...groups.keys()].sort((a, b) => (a === "" ? -1 : b === "" ? 1 : a.localeCompare(b)));
  for (const category of categories) {
    if (category && groups.size > 1) {
      const tr = document.createElement("tr");
      tr.innerHTML = `<th class="category" colspan="2">${escapeHtml(category)}</th>`;
      tbody.append(tr);
    }
    for (const row of groups.get(category)!) tbody.append(propertyRow(key, row));
  }
  container.innerHTML = header;
  container.append(table);
  if (!rows.length) {
    container.insertAdjacentHTML("beforeend", `<div class="properties-empty">No properties match “${escapeHtml(filter)}”.</div>`);
  }
}

/** Shows the current object's properties again, e.g. after the filter changed. */
export function refreshProperties(): void {
  showProperties(editor.propertiesKey);
}

function propertyRow(key: string, row: PropertyRow): HTMLTableRowElement {
  const tr = document.createElement("tr");
  const name = document.createElement("td");
  name.className = "property-name";
  name.textContent = row.name;
  name.title = row.description ? `${row.name}: ${row.description}` : row.name;
  const cell = document.createElement("td");
  const editor = document.createElement("div");
  editor.className = "property-editor";
  editor.append(propertyEditor(key, row));
  if (row.editable) {
    const reset = Object.assign(document.createElement("sl-icon-button") as SlIconButton, {
      name: "arrow-return-left", label: "Restore default value", className: "reset",
    });
    reset.title = "Restore Default Value";
    reset.addEventListener("click", () => afterCommand(api.reset(key, row.id), "Restored the default value"));
    editor.append(reset);
  }
  cell.append(editor);
  tr.append(name, cell);
  return tr;
}
