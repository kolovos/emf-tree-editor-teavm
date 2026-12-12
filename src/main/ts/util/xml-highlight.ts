/**
 * XML syntax highlighting: splits XML into lines of HTML, with spans for markup, attribute names and values,
 * comments, declarations and entities. Constructs that span lines (e.g. a long comment) are highlighted on each.
 */
import { escapeHtml } from "./dom";

type Token = [cls: string | null, text: string];

function tokenize(xml: string): Token[] {
  const tokens: Token[] = [];
  const n = xml.length;
  let i = 0;
  /** Takes text up to and including end (or to the end of the text). */
  const until = (end: string, cls: string | null) => {
    const at = xml.indexOf(end, i);
    const stop = at < 0 ? n : at + end.length;
    tokens.push([cls, xml.slice(i, stop)]);
    i = stop;
  };
  const isNameChar = (c: string) => !/[\s=/>"'<]/.test(c);
  while (i < n) {
    if (xml.startsWith("<!--", i)) until("-->", "xml-comment");
    else if (xml.startsWith("<?", i)) until("?>", "xml-decl");
    else if (xml.startsWith("<![CDATA[", i)) until("]]>", "xml-cdata");
    else if (xml.startsWith("<!", i)) until(">", "xml-decl");
    else if (xml[i] === "<") {
      // A tag: its name, then attributes up to > or />
      let j = i + (xml[i + 1] === "/" ? 2 : 1);
      while (j < n && isNameChar(xml[j])) j++;
      tokens.push(["xml-tag", xml.slice(i, j)]);
      i = j;
      while (i < n) {
        const c = xml[i];
        if (c === ">" || xml.startsWith("/>", i)) {
          const end = c === ">" ? 1 : 2;
          tokens.push(["xml-tag", xml.slice(i, i + end)]);
          i += end;
          break;
        } else if (c === '"' || c === "'") {
          const close = xml.indexOf(c, i + 1);
          const stop = close < 0 ? n : close + 1;
          tokens.push(["xml-value", xml.slice(i, stop)]);
          i = stop;
        } else if (isNameChar(c)) {
          let k = i;
          while (k < n && isNameChar(xml[k])) k++;
          tokens.push(["xml-attr", xml.slice(i, k)]);
          i = k;
        } else {
          tokens.push([null, c]);
          i++;
        }
      }
    } else {
      // Text, with entities
      let j = i;
      while (j < n && xml[j] !== "<" && xml[j] !== "&") j++;
      if (j > i) tokens.push([null, xml.slice(i, j)]);
      i = j;
      if (xml[i] === "&") {
        const semi = xml.indexOf(";", i);
        const stop = semi < 0 || semi - i > 12 ? i + 1 : semi + 1;
        tokens.push(["xml-entity", xml.slice(i, stop)]);
        i = stop;
      }
    }
  }
  return tokens;
}

/** The lines of the XML as HTML, highlighted. */
export function highlightXml(xml: string): string[] {
  const lines: string[] = [""];
  for (const [cls, text] of tokenize(xml)) {
    text.split("\n").forEach((part, index) => {
      if (index > 0) lines.push("");
      if (!part) return;
      const html = escapeHtml(part);
      lines[lines.length - 1] += cls ? `<span class="${cls}">${html}</span>` : html;
    });
  }
  return lines;
}
