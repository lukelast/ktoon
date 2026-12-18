// Interpolate the strands between two Bezier curves on each side of the example.
document.querySelectorAll(".ribbons g").forEach((group, side) => {
  for (let n = 0; n <= 40; n++) {
    const t = n / 40;
    const strand = document.createElementNS(group.namespaceURI, "path");
    const start = side ? 135 + t * 295 : 30 + t * 270;
    const crest = side ? -30 - t * 30 : 10 + t * 100;
    strand.setAttribute("d", `M-40 ${start}
      C140 ${crest} 200 ${490 - t * 410} 340 ${430 - t * 70}
      S495 ${350 + t * 220} 610 480`);
    strand.setAttribute("opacity", 0.23 + 0.55 * Math.sin(t * Math.PI));
    group.append(strand);
  }
});

const inputs = document.querySelectorAll(".source [aria-controls]");
for (const button of inputs) {
  button.disabled = false;
  button.hidden = false;
  button.addEventListener("click", () => {
    for (const input of inputs) {
      input.setAttribute("aria-pressed", input === button);
      const example = document.getElementById(input.getAttribute("aria-controls"));
      example.setAttribute("aria-hidden", input !== button);
    }
  });
}

const message = document.querySelector(".status");
let timeout;
for (const button of document.querySelectorAll(".copy")) {
  button.hidden = false;
  button.addEventListener("click", async () => {
    const panel = button.closest(".source, .result, .console");
    const code = panel.querySelector('pre:not([aria-hidden="true"]) code');
    try {
      await navigator.clipboard.writeText(code.textContent);
      message.textContent = "Copied to clipboard";
    } catch {
      const range = document.createRange();
      range.selectNodeContents(code);
      const selection = window.getSelection();
      selection.removeAllRanges();
      selection.addRange(range);
      message.textContent = "Text selected. Use your device’s copy command.";
    }
    clearTimeout(timeout);
    timeout = setTimeout(() => { message.textContent = ""; }, 2500);
  });
}
