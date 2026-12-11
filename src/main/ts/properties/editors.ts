/** Editors for property values, by kind: text, boolean, choice (enum or reference), list, or read-only. */
import type { SlCheckbox, SlIconButton, SlInput, SlSelect, SlTextarea } from "@shoelace-style/shoelace";
import { api } from "../api/java";
import type { BooleanProperty, ChoiceProperty, ListProperty, PropertyRow, TextProperty } from "../api/types";
import { afterCommand } from "../commands";
import { escapeHtml } from "../util/dom";
import { iconHtml } from "../util/icons";
import { error } from "../util/notify";
import { openListEditor } from "./list-editor";

export function propertyEditor(key: string, row: PropertyRow): HTMLElement {
  switch (row.kind) {
    case "text": return textEditor(key, row);
    case "boolean": return booleanEditor(key, row);
    case "choice": return choiceEditor(key, row);
    case "list": return listEditor(key, row);
    default: {
      const span = document.createElement("div");
      span.className = "property-readonly";
      span.textContent = row.display;
      span.title = row.display;
      return span;
    }
  }
}

function textEditor(key: string, row: TextProperty): HTMLElement {
  const input = document.createElement(row.multiLine ? "sl-textarea" : "sl-input") as SlInput | SlTextarea;
  input.size = "small";
  input.value = row.value;
  if (row.multiLine) (input as SlTextarea).rows = 3;
  input.setAttribute("autocomplete", "off");
  input.addEventListener("sl-change", () => {
    if (input.value === row.value) return;
    const result = api.setText(key, row.id, input.value);
    if (result.ok) {
      input.classList.remove("invalid");
      afterCommand(result, `Set ${row.name}`);
    } else {
      input.classList.add("invalid");
      error(result.error);
    }
  });
  input.addEventListener("keydown", (e) => {
    if (e.key === "Escape") {
      input.value = row.value;
      input.classList.remove("invalid");
    }
  });
  return input;
}

function booleanEditor(key: string, row: BooleanProperty): HTMLElement {
  const box = document.createElement("sl-checkbox") as SlCheckbox;
  box.size = "small";
  box.checked = row.value;
  box.textContent = row.value ? "true" : "false";
  box.addEventListener("sl-change", () => afterCommand(api.setBoolean(key, row.id, box.checked), `Set ${row.name}`));
  return box;
}

/** A choice of values; "" with no icon is the null value, offered by clearing the selection. */
function choiceEditor(key: string, row: ChoiceProperty): HTMLElement {
  const select = document.createElement("sl-select") as SlSelect;
  select.size = "small";
  select.hoist = true;
  select.placeholder = "(none)";
  const isNull = (c: { label: string; icon: string | null }) => c.label === "" && !c.icon;
  select.innerHTML = row.choices
    .map((c, i) => isNull(c) ? "" : `<sl-option value="c${i}">${c.icon ? `<span slot="prefix">${iconHtml(c.icon)}</span>` : ""}${escapeHtml(c.label)}</sl-option>`)
    .join("");
  if (row.choices.some(isNull)) select.clearable = true;
  select.value = row.selected >= 0 ? `c${row.selected}` : "";
  select.addEventListener("sl-change", () => {
    const value = select.value as string;
    const index = value ? Number(value.substring(1)) : -1;
    if (index === row.selected) return;
    afterCommand(api.setChoice(key, row.id, index), `Set ${row.name}`);
  });
  return select;
}

/** A many-valued property: its values, edited in the list editor dialog. */
function listEditor(key: string, row: ListProperty): HTMLElement {
  const box = document.createElement("div");
  box.className = "property-list";
  const text = document.createElement("span");
  text.className = "property-list-text" + (row.items.length ? "" : " empty");
  text.textContent = row.items.length ? row.items.map((i) => i.label).join(", ") : "(empty)";
  text.title = text.textContent;
  const edit = Object.assign(document.createElement("sl-icon-button") as SlIconButton, { name: "three-dots", label: "Edit" });
  edit.title = "Edit " + row.name;
  edit.addEventListener("click", () => openListEditor(key, row));
  text.addEventListener("dblclick", () => openListEditor(key, row));
  box.append(text, edit);
  return box;
}
