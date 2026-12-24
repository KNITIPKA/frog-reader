'use strict';

const stage = document.getElementById('diagram-stage');
globalThis.mermaidSvgResult = null;

// Convert the styles AndroidSVG needs into SVG presentation attributes. The
// registered Mermaid diagrams use selectors and CSS custom properties that
// otherwise may depend on Chromium's CSS engine for colors and labels.
const svgStyles = [
  'color', 'display', 'visibility',
  'fill', 'fill-opacity', 'fill-rule',
  'stroke', 'stroke-opacity', 'stroke-width', 'stroke-linecap', 'stroke-linejoin',
  'stroke-miterlimit', 'stroke-dasharray', 'stroke-dashoffset', 'opacity',
  'font-family', 'font-size', 'font-style', 'font-weight',
  'text-anchor', 'dominant-baseline', 'direction', 'letter-spacing',
  'marker-start', 'marker-mid', 'marker-end', 'clip-path',
  'stop-color', 'stop-opacity',
];
const unsupportedTags = 'script, foreignObject, iframe, image, audio, video, animate, animateMotion, animateTransform, set';

function localSvgReference(value) {
  const match = /^url\(["']?([^"'()]+)["']?\)$/.exec(value);
  if (!match) return 'none';
  const reference = new URL(match[1], document.baseURI);
  if (reference.origin === location.origin && reference.pathname === location.pathname &&
      reference.search === location.search && /^#[\w:.-]+$/.test(reference.hash)) {
    return `url(${reference.hash})`;
  }
  return 'none';
}

function colorJourneyLabels(svg) {
  if (svg.getAttribute('aria-roledescription') !== 'journey') return;
  for (const label of svg.querySelectorAll('text.journey-section, text.task')) {
    const box = label.parentElement.querySelector('rect.journey-section, rect.task');
    if (!box) continue;
    // Mermaid's Journey CSS applies the box fill to the section's SVG text.
    // Pick ink against the actual box color across the three Mermaid themes.
    const rgb = /^rgba?\((\d+), (\d+), (\d+)/.exec(getComputedStyle(box).fill);
    if (!rgb) continue;
    const [red, green, blue] = rgb.slice(1).map(channel => {
      const value = Number(channel) / 255;
      return value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4;
    });
    const luminance = 0.2126 * red + 0.7152 * green + 0.0722 * blue;
    label.style.setProperty('fill', luminance > 0.179 ? 'black' : 'white', 'important');
  }
}

function normalizeMarkerOrient(svg, elements) {
  const markers = new Map();
  for (const marker of svg.querySelectorAll('marker[orient="auto-start-reverse"]')) {
    // AndroidSVG supports SVG 1.1's auto and numeric angles. Give start
    // references a rotated copy to preserve SVG 2's reverse-at-start behavior.
    marker.setAttribute('orient', 'auto');
    markers.set(`url(#${marker.id})`, marker);
  }
  if (markers.size === 0) return;

  const startReferences = new Map();
  for (const node of elements) {
    const reference = node.getAttribute('marker-start');
    const marker = markers.get(reference);
    if (!marker) continue;
    if (!startReferences.has(reference)) {
      const reverse = marker.cloneNode(true);
      reverse.id = `${marker.id}-reverse-start`;
      const group = document.createElementNS(svg.namespaceURI, 'g');
      const x = marker.refX.baseVal.value;
      const y = marker.refY.baseVal.value;
      group.setAttribute('transform', `rotate(180 ${x} ${y})`);
      group.append(...reverse.childNodes);
      reverse.append(group);
      marker.after(reverse);
      startReferences.set(reference, `url(#${reverse.id})`);
    }
    node.setAttribute('marker-start', startReferences.get(reference));
  }
}

function staticSvg(markup) {
  const template = document.createElement('template');
  template.innerHTML = markup;
  const svg = template.content.firstElementChild;
  if (!svg || svg.localName !== 'svg' || svg.namespaceURI !== 'http://www.w3.org/2000/svg') return '';
  if (svg.querySelector('foreignObject')) return '';

  svg.querySelectorAll(unsupportedTags).forEach(node => node.remove());
  svg.querySelectorAll('a').forEach(link => link.replaceWith(...link.childNodes));
  const elements = [svg, ...svg.querySelectorAll('*')];
  if (elements.length > 8_192) return '';
  for (const node of elements) {
    for (const attr of [...node.attributes]) {
      if (attr.localName.toLowerCase().startsWith('on') ||
          (attr.localName === 'href' && !attr.value.startsWith('#'))) {
        node.removeAttributeNode(attr);
      }
    }
  }

  stage.replaceChildren(svg);
  colorJourneyLabels(svg);
  // Chromium exposes computed properties as a live view. Read every value
  // before stripping styles so inheritance and selectors see the original SVG.
  const presentation = elements.map(node => {
    const computed = getComputedStyle(node);
    return svgStyles.map(property => computed.getPropertyValue(property));
  });

  for (const [index, node] of elements.entries()) {
    node.removeAttribute('style');
    for (const [propertyIndex, property] of svgStyles.entries()) {
      const value = presentation[index][propertyIndex];
      if (!value) continue;
      if (value.includes('url(')) {
        node.setAttribute(property, localSvgReference(value));
      } else {
        node.setAttribute(property, value);
      }
    }
  }
  svg.querySelectorAll('style').forEach(node => node.remove());
  // Mermaid splits formatted labels into nested tspans whose leading spaces
  // are significant. AndroidSVG trims each tspan separately by default.
  const id = svg.id;
  svg.removeAttribute('id');
  svg.setAttributeNS('http://www.w3.org/XML/1998/namespace', 'xml:space', 'preserve');
  // AndroidSVG stops reading core attributes at the first id or xml:space.
  // Mermaid's root id scopes its CSS, which has already been materialized.
  if (id) svg.id = id;
  normalizeMarkerOrient(svg, elements);

  // Percentage sizing only works inside the live HTML page. Coil sizes the
  // detached SVG from its viewBox, which also preserves wide and tall diagrams.
  const viewBox = svg.viewBox.baseVal;
  if (viewBox.width <= 0 || viewBox.height <= 0 || viewBox.width > 100_000 || viewBox.height > 100_000) return '';
  svg.setAttribute('width', viewBox.width);
  svg.setAttribute('height', viewBox.height);
  return new XMLSerializer().serializeToString(svg);
}

function renderMermaid(source, theme) {
  globalThis.mermaidSvgResult = null;
  const maxLength = 16_384;
  const maxSvgLength = 1_048_576;
  void (async () => {
    try {
      if (typeof source !== 'string' || source.length > maxLength) throw new Error('Diagram too long');
      mermaid.initialize({
        startOnLoad: false,
        securityLevel: 'strict',
        htmlLabels: false,
        flowchart: { htmlLabels: false },
        journey: { textPlacement: 'tspan' },
        maxTextSize: maxLength,
        maxEdges: 250,
        suppressErrorRendering: true,
        theme,
        ...(theme === 'dark' ? { themeVariables: { useGradient: false } } : {}),
        secure: [
          'secure', 'securityLevel', 'startOnLoad', 'htmlLabels', 'flowchart', 'journey',
          'maxTextSize', 'maxEdges', 'suppressErrorRendering', 'dompurifyConfig',
        ],
      });
      const { svg } = await mermaid.render('frog-diagram', source, stage);
      const normalized = svg.length <= maxSvgLength ? staticSvg(svg) : '';
      globalThis.mermaidSvgResult = normalized.length <= maxSvgLength ? normalized : '';
    } catch {
      globalThis.mermaidSvgResult = '';
    } finally {
      stage.replaceChildren();
    }
  })();
  return true;
}
