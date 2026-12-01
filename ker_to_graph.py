#!/usr/bin/env python3
"""Convert a KER JSON file into a Graphviz graph."""

import argparse
import json
import re
import subprocess
from pathlib import Path


def dot_quote(value):
    escaped = (
        str(value)
        .replace("\\", "\\\\")
        .replace('"', '\\"')
        .replace("\r", "\\r")
        .replace("\n", "\\n")
    )
    return f'"{escaped}"'


def get_state_id(state):
    for prop in state.get("state_properties", []):
        if "thisStateID" in prop:
            return int(prop["thisStateID"])
    raise ValueError("A state is missing thisStateID in state_properties")


def get_page_url(state):
    for prop in state.get("state_properties", []):
        if "pageUrl" in prop:
            return str(prop["pageUrl"])
    return ""


def get_special_value(state, name):
    for item in state.get("v_special", []):
        if name in item:
            return item[name]
    return None


def fallback_label(xpath):
    match = re.search(r"([^/]+)$", xpath.rstrip("/"))
    return match.group(1).replace("_", " ") if match else xpath


def load_labels(path):
    if path is None:
        return {}
    with path.open(encoding="utf-8") as labels_file:
        labels = json.load(labels_file)
    if not isinstance(labels, dict) or not all(
        isinstance(xpath, str) and isinstance(label, str)
        for xpath, label in labels.items()
    ):
        raise ValueError("The labels file must be a JSON object of XPath-to-label strings")
    return labels


def build_dot(ker, labels, title="Keyboard focus graph", skipped_transitions=None):
    raw_states = ker.get("UIGraphStates")
    if not isinstance(raw_states, list):
        raise ValueError("KER JSON must contain a UIGraphStates array")
    if skipped_transitions is None:
        skipped_transitions = []

    states = {}
    for state in raw_states:
        state_id = get_state_id(state)
        if state.get("nodes"):
            states.setdefault(state_id, state)
    if not states:
        raise ValueError("No KER states with nodes were found")

    node_ids = {}
    lines = [
        "digraph KER {",
        "  graph [rankdir=LR, compound=true, overlap=false, splines=true, "
        f"fontname=\"Arial\", label={dot_quote(title)}, labelloc=t];",
        '  node [shape=ellipse, style=filled, fillcolor="#eaf2f8", color="#4a6b82", '
        'fontname="Arial", fontsize=11];',
        '  edge [fontname="Arial", fontsize=10, color="#52616b", arrowsize=0.8];',
    ]

    for state_id, state in sorted(states.items()):
        state_nodes = {}
        for index, node in enumerate(state["nodes"]):
            xpath = node.get("xpath")
            if not isinstance(xpath, str):
                raise ValueError(f"Node {index} in state {state_id} has no XPath")
            node_id = f"state_{state_id}_node_{index}"
            state_nodes[xpath] = node_id
            node_ids[state_id] = state_nodes
        entry = get_special_value(state, "v_entry")
        successor = get_special_value(state, "v_entry_successor")
        state_label = f"UI state {state_id}"
        page_url = get_page_url(state)
        if page_url:
            state_label += f"\n{page_url}"
        lines.append(f"  subgraph cluster_state_{state_id} {{")
        lines.append(
            f"    label={dot_quote(state_label)}; "
            'color="#c7d5df"; style=rounded;'
        )
        for node in state["nodes"]:
            xpath = node["xpath"]
            label = labels.get(xpath) or node.get("name") or fallback_label(xpath)
            attrs = [
                f"label={dot_quote(label)}",
                f"tooltip={dot_quote(xpath)}",
            ]
            if xpath == entry:
                attrs.extend(['fillcolor="#fcf3cf"', 'xlabel="initial focus"'])
            elif xpath == successor:
                attrs.extend(['fillcolor="#d5f5e3"', "penwidth=2", 'xlabel="entry successor"'])
            lines.append(f"    {state_nodes[xpath]} [{', '.join(attrs)}];")
        for edge in state.get("edges", []):
            source = state_nodes.get(edge.get("v_s"))
            target = state_nodes.get(edge.get("v_t"))
            if source is None or target is None:
                raise ValueError(f"An edge in state {state_id} refers to an unknown node")
            lines.append(f"    {source} -> {target} [label={dot_quote(edge.get('phi', ''))}];")
        lines.append("  }")

    seen_transitions = set()
    for state in raw_states:
        source_state_id = get_state_id(state)
        for transition in state.get("stateTransition", []):
            target_state_id = int(transition["nextStateID"])
            key = (
                source_state_id,
                target_state_id,
                transition.get("phi", ""),
                transition.get("v_s"),
                transition.get("v_t"),
            )
            if key in seen_transitions:
                continue
            seen_transitions.add(key)
            source = node_ids.get(source_state_id, {}).get(transition.get("v_s"))
            target = node_ids.get(target_state_id, {}).get(transition.get("v_t"))
            if source is None or target is None:
                missing_endpoints = []
                if source is None:
                    missing_endpoints.append("source")
                if target is None:
                    missing_endpoints.append("target")
                skipped_transitions.append(
                    f"{source_state_id} -> {target_state_id} "
                    f"(missing {', '.join(missing_endpoints)} node)"
                )
                continue
            lines.append(
                f"  {source} -> {target} [label={dot_quote(transition.get('phi', ''))}, "
                'style=dashed, color="#b05a5a", penwidth=1.5, '
                f"tooltip={dot_quote(f'UI state transition to {target_state_id}')}];"
            )

    lines.append("}")
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser(
        description="Build a Graphviz graph from a KER JSON file."
    )
    parser.add_argument("ker_json", type=Path, help="Input KER JSON file")
    parser.add_argument("-o", "--output", type=Path, default=Path("KER-graph.dot"))
    parser.add_argument(
        "--labels",
        type=Path,
        help="JSON object mapping XPath strings to visible UI element names",
    )
    parser.add_argument(
        "--title",
        default="Keyboard focus graph",
        help="Title displayed above the graph",
    )
    parser.add_argument(
        "--svg",
        type=Path,
        help="Also render an SVG at this path (requires Graphviz 'dot')",
    )
    args = parser.parse_args()

    with args.ker_json.open(encoding="utf-8") as ker_file:
        ker = json.load(ker_file)
    labels = load_labels(args.labels)
    skipped_transitions = []
    dot = build_dot(ker, labels, args.title, skipped_transitions)
    args.output.write_text(dot, encoding="utf-8")
    print(f"Wrote {args.output}")
    if skipped_transitions:
        print(
            f"Warning: skipped {len(skipped_transitions)} state transition(s) "
            "because their endpoint nodes are absent:"
        )
        for transition in skipped_transitions:
            print(f"  {transition}")

    if args.svg:
        subprocess.run(
            ["dot", "-Tsvg", str(args.output), "-o", str(args.svg)],
            check=True,
        )
        print(f"Wrote {args.svg}")

    missing = sum(
        1
        for state in ker["UIGraphStates"]
        for node in state.get("nodes", [])
        if not labels.get(node.get("xpath")) and not node.get("name")
    )
    if missing:
        print(
            f"Note: {missing} node(s) had no supplied or stored UI label; "
            "their XPath element names were used."
        )


if __name__ == "__main__":
    main()
