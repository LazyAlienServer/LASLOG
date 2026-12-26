"""Index declared v1 routes, not runtime activation, security decisions or DTO schemas."""

import argparse
from collections import Counter
import itertools
import json
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
APP = Path('back-end/laslog-server')
CORE = APP / 'laslog-core/src/main/java'
APPLICATION = APP / 'laslog-application'
SOURCE_ROOTS = (
    ('laslog-core', CORE),
    ('laslog-application/src/main', APPLICATION / 'src/main/java'),
    ('laslog-application/src/browser', APPLICATION / 'src/browser/java'),
)
INDEX = ROOT / 'specs/api/controller-routes.json'
MAPPINGS = {'RequestMapping': None, **{
    verb.title() + 'Mapping': verb for verb in ('GET', 'POST', 'PUT', 'DELETE', 'PATCH')
}}
ANNOTATION = re.compile(r'@(?:[\w.]+\.)?(?:' + '|'.join(MAPPINGS) + r')\b')
VERBS = ('GET', 'HEAD', 'POST', 'PUT', 'PATCH', 'DELETE', 'OPTIONS', 'TRACE')
TOKEN = re.compile(r'//[^\n]*|/\*.*?\*/|""".*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|[\w$]+|[^\s]', re.S)
DELIMITERS = {'(': ')', '{': '}', '[': ']'}
BFF = (APPLICATION / 'src/browser/java/org/las/log/identity/bff/BffRuntimeConfiguration.java').as_posix()
CONFIG = (APP / 'laslog-core/src/main/resources/application.yml').as_posix()
PROTOCOL = 'specs/zh-CN/web-security/bff-runtime-contract.md#3-routes-and-csrf'

# Entries with application annotations are indexed by the scanner, not repeated here.
# The fixed SDK's SecurityConfigurer installs logoutUrl("/api/auth/logout"); BFF only changes the success handler.
EXTERNAL = (
    ('GET', '/api/auth/login', 'browser', 'redirect', 'LAS SSO SDK LasSsoSessionController.login', PROTOCOL),
    ('GET', '/api/auth/session', 'browser', 'json', 'LAS SSO SDK LasSsoSessionController.session', PROTOCOL),
    ('POST', '/api/auth/logout', 'browser', 'form-redirect', 'LAS SSO SDK LasSsoSecurityConfigurer → Spring Security LogoutFilter', PROTOCOL),
    ('POST', '/api/auth/logout/global', 'browser', 'form-redirect', 'LAS SSO SDK LasSsoGlobalLogoutController', PROTOCOL),
    ('GET', '/oauth2/authorization/las-sso', 'browser', 'oidc-redirect', 'Spring Security OAuth2 client / LAS SSO SDK', PROTOCOL),
    ('GET', '/login/oauth2/code/las-sso', 'browser', 'oidc-redirect', 'Spring Security OAuth2 callback', PROTOCOL),
    ('GET', '/logged-out', 'browser', 'oidc-redirect', 'LAS SSO SDK logout callback', PROTOCOL),
    ('POST', '/internal/oidc/backchannel-logout', 'internal', 'signed-oidc-form', 'LAS SSO SDK', PROTOCOL),
    ('GET', '/actuator/health/liveness', 'internal', 'health-probe', 'Spring Boot Actuator', CONFIG),
    ('GET', '/actuator/health/readiness', 'internal', 'health-probe', 'Spring Boot Actuator', CONFIG),
)


def groups(values):
    """Separate top-level comma expressions without splitting Java annotation arrays."""
    stack, part = [], []
    for value in values:
        if value == ',' and not stack:
            yield part
            part = []
            continue
        if value in DELIMITERS:
            stack.append(DELIMITERS[value])
        elif value in DELIMITERS.values():
            if not stack or stack.pop() != value:
                raise ValueError('Unbalanced annotation delimiters')
        part.append(value)
    if stack:
        raise ValueError('Unclosed annotation delimiters')
    if part:
        yield part


def array(values):
    return list(groups(values[1:-1])) if values[0] == '{' and values[-1] == '}' else [values]


def strings(values):
    if not values:
        raise ValueError('Missing annotation value')
    result = []
    for item in array(values):
        if len(item) != 1 or not item[0].startswith('"'):
            raise ValueError(f'Expected literal mapping string, got {item}')
        result.append(json.loads(item[0]))
    return result


def mapping(name, args):
    attrs = {}
    for part in groups(args):
        key, value = (part[0], part[2:]) if part[1:2] == ['='] else ('value', part)
        if key in attrs or key not in {'value', 'path', 'method', 'name', 'params', 'headers', 'consumes', 'produces'}:
            raise ValueError(f'Unsupported or repeated mapping attribute {key}')
        attrs[key] = value
    if 'path' in attrs and 'value' in attrs:
        raise ValueError('Specify only one of @RequestMapping path/value aliases')
    paths = strings(attrs.get('path', attrs.get('value', ['""']))) or ['']
    methods = [MAPPINGS[name]] if MAPPINGS[name] else []
    if 'method' in attrs:
        if methods:
            raise ValueError(f'Unexpected method on @{name}')
        for item in array(attrs['method']):
            if (len(item) != 1 and item[:-1] != ['RequestMethod', '.']) or not item or item[-1] not in VERBS:
                raise ValueError(f'Expected literal RequestMethod, got {item}')
            methods.append(item[-1])
    conditions = {key: strings(attrs[key]) for key in ('params', 'headers', 'consumes', 'produces') if key in attrs}
    return paths, methods, conditions


def scan(text):
    tokens = [token for token in TOKEN.finditer(text) if not token[0].startswith(('//', '/*'))]
    prefix = ([''], [], {})
    depth = 0
    i = 0
    has_class = False
    while i < len(tokens):
        token = tokens[i]
        i += 1
        if token[0] == '@':
            name = tokens[i][0]
            i += 1
            while i + 1 < len(tokens) and tokens[i][0] == '.':
                name = tokens[i + 1][0]
                i += 2
            args = []
            if i < len(tokens) and tokens[i][0] == '(':
                start = i + 1
                nesting = 1
                i += 1
                while i < len(tokens) and nesting:
                    nesting += (tokens[i][0] == '(') - (tokens[i][0] == ')')
                    i += 1
                if nesting:
                    raise ValueError('Unclosed annotation')
                args = [arg[0] for arg in tokens[start:i-1]]
            if name not in MAPPINGS:
                continue
            direct = mapping(name, args)
            if depth == 0 and not has_class:
                prefix = direct
            elif depth == 1 and has_class:
                for first, second in itertools.product(prefix[0], direct[0]):
                    path = '/' + '/'.join(segment.strip('/') for segment in (first, second) if segment.strip('/'))
                    # Spring RequestMappingInfo combines method conditions by union.
                    for verb in sorted(set(prefix[1] + direct[1])) or ['ANY']:
                        yield verb, path, prefix[2], direct[2]
            else:
                raise ValueError(f'Unsupported mapping depth {depth}')
        elif token[0] in ('class', 'interface', 'record', 'enum') and depth == 0:
            if has_class:
                raise ValueError('Multiple top-level types in mapped source')
            has_class = True
        elif token[0] == '{':
            depth += 1
        elif token[0] == '}':
            depth -= 1


def transport(method, path):
    if (method, path) == ('POST', '/api/auth/reauthenticate'):
        return 'form-redirect'
    if path == '/api/v1/admin/audit/export':
        return 'csv'
    if path == '/api/v1/gateway/execution-commands' and method == 'GET':
        return 'json-long-poll'
    if method == 'GET' and path in (
        '/api/v1/me/profile/avatar',
        '/api/v1/me/profile/thumbnail',
        '/api/v1/profiles/{principalId}/avatar',
        '/api/v1/profiles/{principalId}/thumbnail',
        '/api/v1/polls/{pollId}/ballots/named/people/{principalId}/avatar',
        '/api/v1/works/{workId}/people/{principalId}/avatar',
        '/api/v1/projects/{project}/media/cover/{image}/thumbnail',
        '/api/v1/me/project-invitations/{invitation}/brief/cover/{revision}/{image}/thumbnail',
    ):
        return 'binary-download'
    if method == 'PUT' and path == '/api/v1/me/profile/avatar':
        return 'binary-upload'
    if re.fullmatch(r'/api/v1/(?:announcements|polls|works)/\{\w+\}/files/\{\w+\}/content', path) or path in (
        '/api/v1/projects/{project}/media/{purpose}/{image}/content',
        '/api/v1/projects/{project}/media/{kind}/{document}/{image}/content',
        '/api/v1/projects/{project}/media/post/{post}/{image}/content',
    ):
        return 'binary-headers' if method == 'HEAD' else 'binary-download'
    if method == 'POST' and path in (
        '/api/v1/projects/{project}/media/{purpose}/uploads',
        '/api/v1/projects/{project}/media/{kind}/{document}/uploads',
        '/api/v1/projects/{project}/media/post/{post}/uploads',
    ):
        return 'binary-upload'
    if method == 'POST' and re.fullmatch(
        r'/api/v1/(?:platform/)?(?:announcements|polls|works)/\{\w+\}/(?:interventions/)?files', path
    ):
        return 'binary-upload'
    if path == '/api/v1/platform/announcements/{id}/investigations/files/{file}/content':
        return 'binary-download'
    return 'json'


def generate():
    routes = []
    for tree, relative_root in SOURCE_ROOTS:
        source_root = ROOT / relative_root
        if not source_root.is_dir():
            raise FileNotFoundError(f'Required production Java source root is missing: {source_root}')
        for path in sorted(source_root.rglob('*.java')):
            text = path.read_text(encoding='utf-8')
            if not ANNOTATION.search(text):
                continue
            source = path.relative_to(ROOT).as_posix()
            try:
                for method, route, class_conditions, conditions in scan(text):
                    # GatewaySecurityConfiguration owns this namespace even for controllers in the browser source set.
                    if route.startswith('/api/v1/gateway/'):
                        channel = 'machine'
                    elif tree == 'laslog-application/src/browser' and route.startswith(('/api/v1/', '/api/auth/')):
                        channel = 'browser'
                    else:
                        raise ValueError(f'Unclassified route {method} {route}')
                    wire = transport(method, route)
                    entry = dict(method=method, path=route, channel=channel, transport=wire,
                                 typedEligible=channel == 'browser' and wire == 'json' and method != 'ANY',
                                 source=source)
                    if class_conditions:
                        entry['classConditions'] = class_conditions
                    if conditions:
                        entry['methodConditions'] = conditions
                    routes.append(entry)
            except ValueError as error:
                raise ValueError(f'{source}: {error}') from error
    protocol = [dict(method=m, path=p, channel=c, transport=t, typedEligible=c == 'browser' and t == 'json',
                     owner=o, source=s, configuration=BFF if s == PROTOCOL else CONFIG)
                for m, p, c, t, o, s in EXTERNAL]
    keys = Counter((row['method'], row['path']) for row in routes + protocol)
    if any(count > 1 for count in keys.values()):
        raise ValueError(f'Duplicate route keys: {[key for key, count in keys.items() if count > 1]}')
    key = lambda row: (row['path'], row['method'])
    return dict(version='v1', scope='Production core and application main/browser declared mappings plus supported non-controller routes; framework implicit HEAD/OPTIONS, denied framework endpoints and SPA routes are not separate operations.',
                counts=dict(annotated=len(routes), protocol=len(protocol), total=len(routes) + len(protocol),
                            byChannel=dict(sorted(Counter(row['channel'] for row in routes + protocol).items())),
                            typedEligible=sum(row['typedEligible'] for row in routes + protocol)),
                routes=sorted(routes, key=key), protocolRoutes=sorted(protocol, key=key))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument('--write', action='store_true', help='Regenerate the declared route index')
    mode.add_argument('--check', action='store_true', help='Compare checked-in bytes with the source index')
    options = parser.parse_args()
    try:
        index = generate()
        content = (json.dumps(index, ensure_ascii=False, indent=2) + '\n').encode('utf-8')
        if options.write:
            INDEX.write_bytes(content)
        elif INDEX.read_bytes() != content:
            raise ValueError(f'{INDEX.name} is stale; use routes.py --write')
        print(json.dumps(index['counts'], sort_keys=True))
    except (OSError, ValueError) as error:
        print(error, file=sys.stderr)
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
