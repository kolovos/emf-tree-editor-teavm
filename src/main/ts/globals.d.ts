// Wunderbaum is loaded as a script (vendor/wunderbaum/wunderbaum.umd.min.js), which defines the global mar10.
declare const mar10: { Wunderbaum: typeof import("wunderbaum").Wunderbaum };

interface Window {
  /** Set by index.html when teavm/classes.js fails to load. */
  teavmLoadError?: boolean;
}
