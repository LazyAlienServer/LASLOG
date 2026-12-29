"""Offline checks of current operator, user and integration guides. No installer actions."""
import re
import subprocess
import sys
import unicodedata
from functools import cache
from urllib.parse import unquote, urlsplit

from package_candidate import ROOT, guide_sources, package_version, require, verify_description, verify_host_files

PYTHON = [sys.executable, '-E', '-s', '-B', '-X', 'utf8']
LINK = re.compile(r'\]\(<?([^<>\s)]+)>?(?:\s+"[^"]*")?\)')
COMMAND = re.compile(r'(?:deploy/(laslog|database/laslog_db|database/provision|website)\.py|"\$\{website\[@\]\}") '
                     r'([a-z][a-z-]*)([^\n`]*)')


def prose(source):
    fence = None
    for number, line in enumerate(source.read_text('utf-8').splitlines(), 1):
        marker = re.match(r'^ {0,3}(`{3,}|~{3,})', line)
        if fence:
            if marker and marker[1].startswith(fence) and not line[marker.end():].strip():
                fence = None
        elif marker:
            fence = marker[1]
        else:
            yield number, line
    require(not fence, f'Unclosed code fence: {source}')


@cache
def anchors(source):
    used = set()
    for _, line in prose(source):
        used.update(re.findall(r'<a (?:name|id)="([^"]+)"', line))
        title = re.match(r'^ {0,3}#{1,6}\s+(.+?)(?:\s+#+)?\s*$', line)
        if not title:
            continue
        text = re.sub(r'\[([^\]]+)\]\([^)]+\)', r'\1', title[1])
        slug = ''.join('-' if ch == ' ' else ch for ch in text.lower()
                       if ch in ' -_' or unicodedata.category(ch)[0] in 'LMN')
        anchor, suffix = slug, 0
        while anchor in used:
            suffix += 1
            anchor = f'{slug}-{suffix}'
        used.add(anchor)
    return used


def check_links(sources):
    failures = []
    for source in sorted(sources):
        for number, line in prose(source):
            for url in LINK.findall(line):
                link = urlsplit(url)
                if link.scheme or link.netloc:
                    continue
                target = (source.parent / unquote(link.path)).resolve() if link.path else source
                if (not target.is_relative_to(ROOT) or not target.exists() or
                        (link.fragment and target.suffix == '.md' and unquote(link.fragment) not in anchors(target))):
                    failures.append(f'{source.relative_to(ROOT)}:{number}: {url}')
    require(not failures, 'Missing document destinations:\n' + '\n'.join(failures))


@cache
def help_text(tool, action):
    # Never run a shell command from Markdown. Only request help for a known launcher.
    return subprocess.check_output([*PYTHON, f'deploy/{tool}.py', action, '--help'],
                                   cwd=ROOT, encoding='utf-8', stdin=subprocess.DEVNULL)


def check_examples(guides):
    verify_description(ROOT)
    verify_host_files(ROOT)
    for name in ('guide/independent-browser-sessions.md', 'guide/browser-sessions.en.md'):
        guide = guides[name].read_text('utf-8')
        answers = re.findall(r'^(?:(<!-- laslog-migration-answers -->)\n)?```json\n(.*?)\n```', guide, re.M | re.S)
        require(sorted(bool(marker) for marker, _ in answers) == [False, True],
                f'{name}: expected one new-site and one marked migration example')
        for marker, example in answers:
            mode = "prior={key:'/private/' + key for key in ('handoff','service_file','tls_key')}" if marker else ''
            subprocess.run([*PYTHON, '-c',
                            'import website as w; w.read_answers(w.read_questionnaire(w.laslog.ROOT)["fields"]'
                            + (', ' + mode if mode else '') + ')'],
                           cwd=ROOT / 'deploy', input=example, encoding='utf-8', check=True)
    for path in guides.values():
        text = re.sub(r'\\\n\s*', ' ', path.read_text('utf-8'))
        for tool, action, args in COMMAND.findall(text):
            usage = help_text(tool or 'website', action)
            for flag in re.findall(r'(?<!\S)--[a-z][a-z0-9-]*', args):
                require(re.search(re.escape(flag) + r'(?![\w-])', usage), f'{path.name}: unknown {action} flag {flag}')


def main():
    version = package_version()
    guides = guide_sources(version)
    release = guides['README.md']
    require(version in release.read_text('utf-8').splitlines()[0], f'Expected release guide for {version}')
    sources = {*guides.values(), ROOT / 'README.md', ROOT / 'ROADMAP.md', ROOT / 'CONTRIBUTING.md',
               ROOT / 'CHANGELOG.md', ROOT / 'docs/README.md', ROOT / 'front-end/README.md',
               ROOT / 'back-end/laslog-server/README.md', ROOT / 'specs/README.md', ROOT / 'specs/zh-CN/README.md'}
    for directory in ('docs/zh-CN', 'specs/zh-CN/api'):
        sources.update((ROOT / directory).rglob('*.md'))
    for locale in ('', 'zh-CN'):
        for name in ('independent-browser-sessions', 'monitoring'):
            sources.add(ROOT / 'docs' / locale / 'operations' / f'{name}.md')
    check_links(sources)
    check_examples(guides)
    print(f'{version}: {len(sources)} current documents, {len(guides)} distribution guides, '
          f'{help_text.cache_info().currsize} CLI help pages and website configuration verified.')


if __name__ == '__main__':
    main()
