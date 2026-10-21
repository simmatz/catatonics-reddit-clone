export function containsHtml(value: string): boolean {
  const template = document.createElement('template');
  template.innerHTML = value;
  const nodes = template.content.childNodes;

  return nodes.length > 1 || (nodes.length === 1 && nodes[0].nodeType !== Node.TEXT_NODE);
}
