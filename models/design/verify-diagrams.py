"""Validate the design previews and the lesson 6 ER model against its SQL snapshot.

Python standard library only. The SQL parser supports the explicit CREATE TABLE
syntax used by this snapshot, not arbitrary MySQL. HTML is the editable diagram
source; SVG is the corresponding documentation preview.
"""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent
BUSINESS_VIEWS = ('er-account', 'er-forum', 'er-chat', 'er-chat-block',
                  'er-membership', 'er-governance', 'er-report-targets')
TECHNICAL_VIEWS = ('appendix/er-chat-delivery', 'appendix/er-infrastructure')
ER_FILES = BUSINESS_VIEWS + TECHNICAL_VIEWS

# Stronger domain cardinalities, with their enforcement described in HLD §4.3.
# These are not inferred from an FK: the corresponding transaction enforces them.
BUSINESS_CARDINALITIES = {
    ('chat_read_position', 'conversation_id', 'chat_conversation'):
        ('conversation-two-read-positions', '1', '2'),
    ('moderation_evidence', 'report_id', 'moderation_report'):
        ('report-requires-evidence', '1', '1..*'),
}

def split_definitions(body):
    start, depth, quoted = 0, 0, False
    for i, char in enumerate(body):
        if char == "'":
            quoted = not quoted
        if quoted:
            continue
        depth += (char == '(') - (char == ')')
        if char == ',' and depth == 0:
            yield body[start:i].strip()
            start = i + 1
    yield body[start:].strip()


def parse_schema(text):
    text = re.sub(r'--[^\n]*', '', text)
    tables = {}
    for name, body in re.findall(r'CREATE TABLE (\w+) \((.*?)\) ENGINE=.*?;', text, re.S):
        columns, primary, unique, foreign = {}, [], [], []
        for definition in split_definitions(body):
            definition = re.sub(r'\s+', ' ', definition)
            definition = re.sub(r'^CONSTRAINT \w+ ', '', definition)
            fk = re.match(r'FOREIGN KEY \((\w+)\) REFERENCES (\w+)\s*\((\w+)\)', definition)
            key = re.match(r'(PRIMARY KEY|UNIQUE(?: KEY)?)(?: \w+)? \(([^)]+)\)', definition)
            if fk:
                foreign.append(fk.groups())
            elif key:
                fields = [x.strip() for x in key[2].split(',')]
                if key[1] == 'PRIMARY KEY':
                    primary = fields
                else:
                    unique.append(fields)
            elif not definition.startswith(('CHECK', 'INDEX', 'KEY')):
                col = re.match(r'(\w+) ((?:BIGINT|INT|TINYINT|BOOLEAN|MEDIUMTEXT|TEXT|JSON|BLOB|MEDIUMBLOB|TIMESTAMP|DATETIME|VARCHAR|CHAR)(?:\(\d+\))?)(.*)', definition)
                if not col:
                    raise ValueError(f'Unsupported SQL definition: {name}: {definition}')
                field, typ, tail = col.groups()
                columns[field] = (typ, 'NOT NULL' not in tail and 'PRIMARY KEY' not in tail)
                if 'PRIMARY KEY' in tail:
                    primary.append(field)
                if 'UNIQUE' in tail:
                    unique.append([field])
        assert primary and set(primary) <= columns.keys(), name
        for key in unique:
            assert set(key) <= columns.keys(), (name, key)
        tables[name] = dict(columns=columns, primary=primary, unique=unique, foreign=foreign)
    for name, table in tables.items():
        for field, parent, key in table['foreign']:
            assert field in table['columns'] and key in tables[parent]['columns'], (name, field)
            assert table['columns'][field][0] == tables[parent]['columns'][key][0], (name, field)
    return tables



def svg_tree(path):
    source = path.read_text(encoding='utf-8')
    match = re.search(r'<svg\b.*?</svg>', source, re.S)
    assert match, f'No SVG: {path.name}'
    tree = ET.fromstring(match[0])
    for element in tree.iter():
        element.tag = element.tag.split('}')[-1]
    return tree


def drawing_geometry(tree):
    # Export namespaces definition IDs and adds CSS; actual drawing stays equal.
    return [(e.tag, tuple((a, e.get(a)) for a in
             ('x', 'y', 'x1', 'x2', 'y1', 'y2', 'width', 'height', 'd', 'points',
              'font-family', 'font-size', 'text-anchor', 'stroke-dasharray')), ''.join(e.itertext()).strip()
             if e.tag == 'text' else '')
            for e in tree.iter() if e.tag in ('rect', 'path', 'line', 'text', 'polygon')]


def main():
    tables = parse_schema((ROOT / 'database-schema.sql').read_text(encoding='utf-8'))
    migration = (ROOT.parents[1] / 'backend/src/main/resources/db/migration/V19__email_authentication.sql').read_text(encoding='utf-8')
    snapshot = (ROOT / 'database-schema.sql').read_text(encoding='utf-8')
    for name in ('email_credential', 'email_verification', 'auth_rate_limit'):
        pattern = rf'CREATE TABLE {name} \(.*?;'
        assert re.search(pattern, migration, re.S)[0] == re.search(pattern, snapshot, re.S)[0], (name, 'auth snapshot differs from V19')
    expected = {(name, field, parent) for name, t in tables.items()
                for field, parent, _ in t['foreign']}
    entities, relationships, shown_fields, associations = set(), [], {}, []
    for slug in ER_FILES:
        path = ROOT / f'{slug}.html'
        tree = svg_tree(path)
        nodes = [e for e in tree.iter('g') if e.get('data-entity')]
        assert len(nodes) <= 8, (slug, 'ER entity budget exceeded')
        for node in nodes:
            name = node.get('data-entity')
            fields = set(node.get('data-fields', '').split())
            assert name in tables and fields <= tables[name]['columns'].keys(), (slug, name)
            assert set(tables[name]['primary']) <= fields, (slug, name, 'missing primary key')
            entities.add(name)
            shown_fields.setdefault(name, set()).update(fields)
        edges = [e for e in tree.iter('g') if e.get('data-fk')]
        semantic = [e for e in tree.iter('g') if e.get('data-association')]
        assert len(edges) + len(semantic) <= 12, slug
        for edge in edges:
            child, field, parent = (edge.get('data-child'), edge.get('data-fk'), edge.get('data-parent'))
            key = (child, field, parent)
            assert key in expected, (slug, key, 'unknown foreign key')
            assert parent in [n.get('data-entity') for n in nodes], (slug, parent)
            assert child in [n.get('data-entity') for n in nodes], (slug, child)
            table = tables[child]
            nullable = table['columns'][field][1]
            unique = [field] in [table['primary']] + table['unique']
            parent_card, child_card = ('0..1' if nullable else '1'), ('0..1' if unique else '0..*')
            if key in BUSINESS_CARDINALITIES:
                rule, parent_card, child_card = BUSINESS_CARDINALITIES[key]
                assert edge.get('data-business-rule') == rule, key
                assert edge.get('data-enforcement') == 'database+application', key
            else:
                assert edge.get('data-business-rule') is None, key
                assert edge.get('data-enforcement') == 'database', key
            assert edge.get('data-parent-cardinality') == parent_card, key
            assert edge.get('data-child-cardinality') == child_card, key
            labels = [e.text for e in edge.iter('text')]
            assert labels[:2] == [parent_card, child_card], (key, 'visible cardinalities differ')
            relationships.append(key)
        for relation in semantic:
            assert relation.get('data-fk') is None, (slug, 'application relation labelled as FK')
            assert relation.get('data-enforcement') == 'application', slug
            assert relation.find('path').get('stroke-dasharray') == '5,4', slug
            kind = relation.get('data-association')
            names = {n.get('data-entity') for n in nodes}
            if kind == 'report-target':
                assert slug == 'er-report-targets', slug
                targets = {'POST': 'forum_post', 'COMMENT': 'forum_comment', 'MESSAGE': 'chat_message'}
                discriminator = relation.get('data-discriminator')
                assert discriminator in targets, discriminator
                assert relation.get('data-parent') == targets[discriminator], discriminator
                assert relation.get('data-child') == 'moderation_report', discriminator
                assert {'moderation_report', targets[discriminator]} <= names, discriminator
                assert relation.get('data-parent-cardinality') == '0..1', discriminator
                assert relation.get('data-child-cardinality') == '0..*', discriminator
                assert [e.text for e in relation.iter('text')][:2] == ['0..1', '0..*'], discriminator
                assert 'XOR' in ''.join(tree.itertext()), 'Missing exactly-one target constraint'
                associations.append((kind, discriminator))
            else:
                raise AssertionError((slug, 'unknown application relation', kind))
    assert entities == tables.keys(), ('missing entities', tables.keys() - entities)
    assert set(relationships) == expected and len(relationships) == len(expected), 'FK coverage mismatch'
    assert len(associations) == 3 and set(associations) == {
        ('report-target', 'POST'),
        ('report-target', 'COMMENT'), ('report-target', 'MESSAGE')}, 'Application association coverage mismatch'
    for child, field, _ in expected:
        assert field in shown_fields[child], (child, field, 'FK field not shown')
    figures = (*ER_FILES, 'architecture', 'application-architecture', 'deployment')
    for slug in figures:
        html = svg_tree(ROOT / f'{slug}.html')
        svg = svg_tree(ROOT / f'{slug}.svg')
        assert drawing_geometry(html) == drawing_geometry(svg), f'{slug}.svg is stale'
        if slug == 'deployment':
            # The deployment preview also shares the inline styles, markers and descriptions.
            assert ET.tostring(html) == ET.tostring(svg), 'deployment.svg differs from the HTML source'
        assert html.get('role') == 'img', slug
        assert list(html)[0].tag == 'title', slug
        name = Path(slug).name
        assert html.find('title').get('id') == f'{name}-title', slug
        assert html.find('desc').get('id') == f'{name}-desc', slug
    print(f'{len(tables)} tables / {len(expected)} FK-backed relationships / 3 application associations: coverage OK.')
    print('7 business ER views + 2 technical appendix views: SQL and application cardinalities checked separately.')
    print(f'{len(figures)} HTML / SVG pairs: geometry, labels and accessible figures synchronized.')


if __name__ == '__main__':
    main()
