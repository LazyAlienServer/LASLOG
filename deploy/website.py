"""Host-local LASLOG installer and standalone operator entry point."""
import argparse
import base64
import configparser
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import shlex
import shutil
import stat
import subprocess
import sys
import tarfile
import tomllib
from uuid import UUID
from zipfile import BadZipFile

import laslog


ACTIONS = ('prepare-site', 'load-image', 'publish-static', 'start', 'health')
PATHS = ('handoff', 'service_file', 'psql', 'storage', 'web_root', 'tls_cert', 'tls_key')
CONFIG_VERSION = 2


def setup(args, root):
    release = root / 'release'
    migrating = args.action == 'migrate'
    allowed = {release}
    runtime = root / 'runtime'
    if not runtime.is_symlink() and (Path(sys.executable).resolve().is_relative_to(runtime)
                                     or migrating and runtime.is_dir()):
        allowed.add(runtime)
    need(set(root.iterdir()) == allowed and release.is_dir() and not release.is_symlink(),
         '新部署根目录只能包含 release 和可选的随包解释器 runtime。')
    questionnaire = read_questionnaire(release)
    previous = prior = None
    if migrating:
        previous = input_path(args.previous_root, root)
        laslog.private(previous, directory=True)
        previous_version = check_prior_release(previous / 'release')
        check_migration_format(previous_version, questionnaire)
        prior = laslog.read_map(previous / 'website.json')
        need(type(prior['uid']) is int and type(prior['gid']) is int, '原网站部署账号记录无效。')
        check_account(prior['uid'], prior['gid'])
    answers = read_answers(questionnaire['fields'], prior=prior)
    settings = {name: answers[name] for name in PATHS}
    settings.update(site_binding(answers), uid=os.geteuid(), gid=os.getegid(), ledger_id=answers['ledger_id'])
    if 'ledger_owner' in answers:
        settings['ledger_owner'] = answers['ledger_owner']
    if 'minecraft.waiting_server' in answers:
        settings['waiting_server'] = answers['minecraft.waiting_server']
    validate_paths(root, settings, fresh=not migrating)
    if migrating:
        validate_paths(previous, prior)
        check_migration_binding(root, previous, prior, settings)
    image = input_path(args.image, root)
    need(image.is_file() and not image.is_relative_to(Path(settings['web_root']))
         and not image.is_relative_to(Path(settings['storage'])), '镜像归档须为外部普通文件。')
    if migrating:
        need(canonical(release / 'SHA256SUMS') and (release / 'deploy/compose.yml').is_file(),
             '目标发行包缺少普通校验清单或 Compose 文件。')
    laslog.check_package()
    laslog.db.check_ledger_uuid(settings['ledger_id'])
    cfg = bound_handoff(settings)
    profiles = runtime_profiles(root, settings, admin='ledger_owner' in settings,
                                previous=(previous, Path(prior['web_root'])) if migrating else None)
    need(len({profiles[laslog.db.BUSINESS]['password'], profiles[laslog.db.LEDGER]['password'],
              cfg['CLIENT_SECRET'], cfg['ACCESS_CLIENT_SECRET'], cfg['REVOCATION_SYNC_CLIENT_SECRET']}) == 5,
         '业务库、台账与三套 SSO 口令必须分别独立。')
    receipt = read_json(release / 'provenance/release.json')
    need(receipt.get('checkoutDirty') is False, '只接受干净源码生成的 LASLOG 发行包。')
    settings.update(image_id=args.image_id, archive_sha256=args.image_sha256,
                    jar_sha256=file_digest(release / f"backend/laslog-server-{receipt['version']}.jar"))
    nginx = nginx_config(release, settings)

    if args.action == 'check':
        with image.open('rb') as source:
            check_archive_digest(hashlib.file_digest(source, 'sha256').hexdigest(), settings)
            source.seek(0)
            check_image_archive(source, settings)
        print('网站部署预检通过；未写入文件或连接服务。')
        return

    config = minecraft = None
    if migrating:
        config = migrated_application(previous, settings, cfg, profiles, previous_version)
        _, minecraft = migrated_runtime(previous, prior, previous_version)
    elif settings['gateway']:
        minecraft = minecraft_profile(settings['activity'])
    stage_installation(root, settings, image, nginx, config, minecraft)


def stage_installation(root, settings, image, nginx, config, minecraft):
    archive = root / 'laslog-image.tar.gz'
    with image.open('rb') as source, archive.open('x+b') as target:
        try:
            digest = hashlib.sha256()
            while block := source.read(1024 * 1024):
                digest.update(block)
                target.write(block)
            check_archive_digest(digest.hexdigest(), settings)
            target.seek(0)
            settings['image_tag'], settings['oci_id'] = check_image_archive(target, settings)
        except BaseException:
            archive.unlink()
            raise
    write_file(root / 'website.json', json_text(settings))
    write_file(root / 'compose.env', compose_settings(root, settings, settings['image_id']))
    write_file(root / 'nginx.conf', nginx)
    if minecraft is not None:
        write_file(root / 'minecraft.yml', json_text(minecraft))
        write_file(root / 'compose.minecraft.yml', json_text(minecraft_compose(root)))
        if config is None:
            print('Minecraft 已启用：请按 release/guide/gateway.md 登记网关；凭据仅注入 Velocity 进程。')
        print('Velocity 等候设置：使用站点选定的等候服。' if 'waiting_server' in settings
              else 'Velocity 等候设置：省略 waiting-server，使用 Limbo。')
    if config is None:
        actions = ACTIONS + (('install-ledger',) if 'ledger_owner' in settings else ())
    else:
        directory = root / 'config'
        directory.mkdir(mode=0o700)
        for name, document in config.items():
            write_file(directory / name, json_text(document))
        actions = tuple(action for action in ACTIONS if action != 'prepare-site') + ('upgrade-stage',)
    for action in actions:
        command = shlex.join((sys.executable, '-E', '-s', '-B', str(root / 'release/deploy/website.py'), action))
        write_file(root / action, '#!/bin/sh\nexec ' + command + ' "$@"\n', 0o700)
    print('已生成网站操作入口，未连接数据库、发布网页、导入镜像或启动服务。')


def doctor(args, root, settings):
    need(settings.get('image_id') == args.image_id and settings.get('archive_sha256') == args.image_sha256,
         '网站部署与指定镜像摘要不符；不要在现有数据上重新安装。')
    validate_paths(root, settings)
    try:
        laslog.check_package()
        cfg = bound_handoff(settings)
        profiles = runtime_profiles(root, settings)
        migrated_application(root, settings, cfg, profiles, CONFIG_VERSION)
    except (laslog.Blocked, KeyError, OSError, TypeError, BadZipFile, configparser.Error) as error:
        if isinstance(error, FileNotFoundError) and not (root / 'config').exists():
            raise OperatorError('尚未生成应用配置；初始化台账后执行 prepare-site。') from None
        raise OperatorError('无法核对 LASLOG 包、私有配置和作品卷标识；先检查 prepare-site 与启动结果。') from None
    runtime_id = check_compose(root, settings)
    web = Path(settings['web_root'])
    need(web.is_dir(), '网页尚未发布，请执行 publish-static；不要公开 release 目录。')
    expected = manifest_web_files(root / 'release')
    actual = public_files(web)
    need(actual.keys() == expected.keys() and all(file_digest(path) == expected[name] for name, path in actual.items()),
         'Nginx 静态目录与发行清单不符；应仅包含本次发布的公开网页。')
    check_image(settings, runtime_id)
    ids = docker((*compose_args(root, settings), 'ps', '-q', 'laslog'), capture=True).splitlines()
    need(len(ids) == 1 and re.fullmatch(r'[a-f0-9]{64}', ids[0]), '未找到唯一运行中的 LASLOG Compose 容器。')
    # Compose reuses a project name across upgrades. An old instance may even use the same image.
    fmt = '{{.Image}} {{.Config.User}} {{.State.Health.Status}}\n{{json .Mounts}}'
    identity, mounts = docker(('inspect', '--type', 'container', '--format', fmt, ids[0]), capture=True).splitlines()
    need(identity == f'{runtime_id} {settings["uid"]}:{settings["gid"]} healthy',
         'LASLOG 容器不健康或未使用指定镜像及非 root 账号。')
    expected_mounts = {'/etc/laslog/application.yml': (str(root / 'config/application.yml'), False),
                       settings['storage']: (settings['storage'], True)}
    if settings['gateway']:
        expected_mounts['/etc/laslog/minecraft.yml'] = (str(root / 'minecraft.yml'), False)
    need({m['Destination']: (m['Source'], m['RW']) for m in json.loads(mounts) if m['Type'] == 'bind'}
         == expected_mounts, '运行中的 LASLOG 容器没有挂载本次配置和作品卷，请确认已切换到目标目录。')
    p3_command(root, 'health')
    print('网站本机检查通过；另行通过 nginx -t、HTTPS 登录回跳及管理员流程验收后再开放入口。')


class OperatorError(ValueError):
    """Actionable without exposing the input values."""


def need(ok, message):
    if not ok:
        raise OperatorError(message)


def read_questionnaire(release):
    with (release / 'deploy/configure.toml').open('rb') as stream:
        return tomllib.load(stream)


def check_migration_format(previous_version, target):
    version = target['config_version']
    need(target['format'] == 1 and target['component'] == 'laslog' and type(previous_version) is int
         and type(version) is int and version == CONFIG_VERSION and previous_version in (1, CONFIG_VERSION),
         '不支持此 LASLOG 配置版本迁移；请按对应版本的升级手册处理。')


def read_supplied():
    raw = sys.stdin.buffer.read(32769)
    need(len(raw) <= 32768, '站点配置 JSON 过长。')
    try:
        supplied = json.loads(raw.decode('utf-8'), object_pairs_hook=laslog.unique)
    except (ValueError, RecursionError, laslog.Blocked):
        raise OperatorError('请输入不含重复字段的扁平 UTF-8 JSON 对象。') from None
    need(type(supplied) is dict, '站点配置必须为扁平 JSON 对象。')
    return supplied


def validate_answer(field, value):
    types = {'boolean': bool, 'integer': int, 'string': str, 'domain': str,
             'file': str, 'private_file': str, 'directory': str}
    kind = field['type']
    need(type(value) is types[kind] and (kind != 'integer' or field['min'] <= value <= field['max'])
         and (type(value) is not str or bool(value)), f"字段类型、范围或内容无效：{field['key']}。")
    if kind == 'domain':
        validate_domain(value)


def migrate_options(release, previous_version):
    questionnaire = read_questionnaire(release)
    check_migration_format(previous_version, questionnaire)
    fields = {field['key']: field for field in questionnaire['fields']
              if field['type'] != 'private_file' and field['key'] != 'ledger_owner'}
    supplied = read_supplied()
    need(supplied.keys() <= fields.keys(), '迁移选项只能包含受支持的公开字段，不能包含台账初始化选项。')
    for key, value in supplied.items():
        validate_answer(fields[key], value)
    print(json_text(supplied), end='')


def read_answers(fields, *, prior=None):
    supplied = read_supplied()
    need(supplied.keys() <= {field['key'] for field in fields}, '站点配置只能包含已知字段。')
    answers = {}
    for field in fields:
        key = field['key']
        if 'depends_on' in field and not answers[field['depends_on']]:
            need(key not in supplied, f'未启用的字段必须省略：{key}。')
            continue
        if prior is not None and key == 'ledger_owner':
            need(key not in supplied, '升级必须省略台账初始化选项 ledger_owner。')
            continue
        if prior is not None and field['type'] == 'private_file':
            need(key not in supplied, f'升级必须省略私有路径字段 {key}，沿用原站点路径。')
            value = prior[key]
        elif key in supplied:
            value = supplied[key]
        elif 'default' in field:
            value = field['default']
        else:
            need(not field.get('required'), f'缺少必填字段：{key}。')
            continue
        validate_answer(field, value)
        answers[key] = value
    need(re.fullmatch(r'[a-z][a-z0-9-]{0,31}', answers['site']), '站点名使用小写字母开头的简短标识。')
    need(answers['issuer'] != answers['domain'], 'SSO 和网站须使用不同域名。')
    need(answers['idle_days'] <= answers['absolute_days'], '会话空闲天数不得超过绝对天数。')
    need('minecraft.waiting_server' not in answers or re.fullmatch(r'[A-Za-z0-9_-]{1,64}', answers['minecraft.waiting_server']),
         '等候服注册名无效。')
    return answers


def validate_domain(value):
    labels = value.split('.')
    need(1 < len(labels) and len(value) <= 253 and re.fullmatch('[a-z][a-z0-9-]*', labels[-1])
         and all(re.fullmatch(r'[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?', label) for label in labels)
         and not any(value == suffix or value.endswith('.' + suffix) for suffix in
                     ('example.com', 'example.org', 'example.net', 'example', 'localhost')),
         '请填写实际的小写 DNS 域名，不含协议、端口、路径或占位域名。')


def site_binding(answers):
    return {'site': answers['site'], 'issuer': 'https://' + answers['issuer'],
            'origin': 'https://' + answers['domain'],
            'idle': f"PT{answers['idle_days'] * 86400}S", 'absolute': f"P{answers['absolute_days']}D",
            'gateway': answers['minecraft.enabled'], 'activity': answers.get('minecraft.activity', False)}


def check_account(uid, gid):
    need(sys.platform == 'linux' and os.geteuid() == uid != 0 and os.getegid() == gid != 0,
         '请用原 Linux 非 root 部署账号运行；UID 和 GID 均不得为零。')


def canonical(path):
    return (re.fullmatch(r'/[A-Za-z0-9._/-]+', str(path)) and path.resolve() == path
            and not any((p / '.git').exists() or (p / '.git').is_symlink() for p in (path, *path.parents)))


def input_path(value, root):
    need(re.fullmatch(r'/[A-Za-z0-9._/-]+', value), '外部路径须为规范绝对路径，不允许特殊字符。')
    path = Path(value)
    need(value == str(path) and canonical(path) and not path.is_relative_to(root) and not root.is_relative_to(path),
         '外部路径须为 Git 和部署目录外的规范绝对路径，不允许符号链接。')
    return path


def validate_paths(root, settings, *, fresh=False):
    paths = {name: input_path(settings[name], root) for name in PATHS}
    store, web = paths['storage'], paths['web_root']
    need(not store.is_relative_to(web) and not web.is_relative_to(store), '公开目录与私有作品卷必须完全分离。')
    for name in ('handoff', 'service_file', 'tls_cert', 'tls_key', 'psql'):
        path = paths[name]
        need(not path.is_relative_to(web) and not path.is_relative_to(store) and path.is_file(),
             f'--{name.replace("_", "-")} 须为现有普通文件，不得放入网页目录或作品卷。')
    for name in ('handoff', 'service_file'):
        laslog.private(paths[name])
    need(os.access(paths['psql'], os.X_OK), '--psql 不可执行，请指定原版 PostgreSQL psql。')
    need(not paths['tls_cert'].samefile(paths['tls_key']) and not paths['tls_key'].stat().st_mode & 0o027,
         'TLS 证书和私钥必须分离；私钥须禁止其他用户访问和组写入。')
    need(store.is_dir() and store.stat().st_uid == os.geteuid() and stat.S_IMODE(store.stat().st_mode) == 0o700,
         '请预配归部署账号持有的独立 0700 作品卷。')
    if fresh:
        need(not any(store.iterdir()), '新站只接受空作品卷；不得覆盖已有数据。')
        validate_new_web_root(web)
    else:
        need(not web.exists() or web.is_dir(), '公开目录不是普通目录；请检查 --web-root。')


def validate_new_web_root(web):
    need(not web.exists() and web.parent.is_dir(), '--web-root 必须尚不存在，其父目录必须已存在。')


def check_prior_release(release):
    files = {'deploy/configure.toml', 'deploy/compose.yml', 'deploy/nginx.conf.example'}
    manifest = release / 'SHA256SUMS'
    need(canonical(manifest) and manifest.is_file(), '原 LASLOG 发行清单无效。')
    remaining = set(files)
    for line in manifest.read_text('utf-8').splitlines():
        digest, _, relative = line.partition('  ')
        if relative in files:
            path = release / relative
            need(relative in remaining and canonical(path) and path.is_file() and file_digest(path) == digest,
                 '原 LASLOG 配置描述、Compose 或 Nginx 模板与发行清单不符。')
            remaining.remove(relative)
    need(not remaining, '原 LASLOG 发行清单缺少部署配置文件。')
    questionnaire = read_questionnaire(release)
    need(questionnaire['format'] == 1 and questionnaire['component'] == 'laslog', '原 LASLOG 配置描述无效。')
    return questionnaire['config_version']


def check_migration_binding(root, previous, prior, settings):
    for name in settings.keys() - {'web_root'}:
        need(type(prior.get(name)) is type(settings[name]) and prior[name] == settings[name],
             f'升级不能修改站点绑定或运行设置：{name}。')
    need('waiting_server' in settings or 'waiting_server' not in prior, '升级不能清除 Minecraft 等候服设置。')
    prior_web = Path(prior['web_root'])
    web = input_path(settings['web_root'], previous)
    need(all(not path.is_relative_to(prior_web) and not prior_web.is_relative_to(path) for path in (root, web)),
         '候选根目录和网页目录必须与原网页目录完全分离。')
    validate_new_web_root(web)


def same_document(first, second):
    # JSON types matter; Python otherwise treats bool and int as equal.
    return json.dumps(first, sort_keys=True) == json.dumps(second, sort_keys=True)


# V1 (962b0cb) wrote a fixed policy alongside private deployment inputs. Pin only
# those retired constants so a local change is never mistaken for a disposable default.
_V1_POLICY = {
    'application.yml': '6c18680180bb9315a0e06f8f32409f343d47e3a7830ffe3dd365ef939a8c5194',
    'host-tool.yml': '2ff0bb8bd230c4e0f9c859e1ba35ed663d2bd0af73e9186bc0c1a6d5b70cc366',
    'minecraft.yml': 'eaaf59353e1e6f3fcaf068f256b911a3c5ecadc8e5b3815ec7ddbc2f238875d9',
}


def _retired(actual, retained):
    need(isinstance(actual, dict) and retained.keys() <= actual.keys(), '原配置缺少必要的站点参数。')
    extra = {key: value for key, value in actual.items() if key not in retained}
    for key, value in retained.items():
        if isinstance(value, dict):
            nested = _retired(actual[key], value)
            if nested:
                extra[key] = nested
        else:
            need(type(actual[key]) is type(value) and actual[key] == value, '原配置与站点绑定不一致。')
    return extra


def check_managed(name, actual, expected, version):
    if version == 1:
        retained = dict(expected)
        if name == 'application.yml':
            retained['spring'] = {'datasource': expected['spring']['datasource']}
        elif name == 'minecraft.yml':
            del retained['spring']
        policy = json.dumps(_retired(actual, retained), sort_keys=True).encode('utf-8')
        need(hashlib.sha256(policy).hexdigest() == _V1_POLICY[name],
             f'{name} 中的旧版固定参数有变更，不能自动移除，请核对后再迁移。')
    else:
        need(same_document(actual, expected), f'{name} 已偏离托管配置，请核对原站点，不要重新初始化。')


def migrated_application(previous, settings, cfg, profiles, version):
    directory = previous / 'config'
    laslog.private(directory, directory=True)
    need({path.name for path in directory.iterdir()} == {'application.yml', 'host-tool.yml'},
         '原站点私有配置目录不是完整的托管配置。')
    managed = laslog.read_map(directory / 'application.yml')
    profile = managed['laslog']
    store_id = profile['work']['storage']['id']
    need(type(store_id) is str, '原作品卷 UUID 无效。')
    parsed = UUID(store_id)
    need(str(parsed) == store_id and parsed.int != 0, '原作品卷 UUID 无效。')
    store = Path(settings['storage'])
    marker = store / '.laslog-store-id'
    need(not marker.is_symlink() and marker.is_file() and marker.stat().st_size == 37
         and marker.read_bytes() == (store_id + '\n').encode('ascii'),
         '作品卷尚未初始化或标识不符。')
    key = profile['sso']['security-state']['token-keys']['current']
    need(len(base64.b64decode(key, validate=True)) == 32, '原站点令牌密钥无效。')
    expected = laslog.make_settings(cfg, profiles[laslog.db.BUSINESS], profiles[laslog.db.LEDGER],
                                    settings['ledger_id'], store, store_id, key)
    check_managed('application.yml', managed, expected['application.yml'], version)
    check_managed('host-tool.yml', laslog.read_map(directory / 'host-tool.yml'), expected['host-tool.yml'], version)
    return expected


def migrated_runtime(previous, prior, version):
    for name in ('compose.env', 'nginx.conf'):
        laslog.private(previous / name)
    need((previous / 'nginx.conf').read_text('utf-8') == nginx_config(previous / 'release', prior),
         '原站点 Nginx 配置已偏离交付模板。')
    need(all(re.fullmatch(r'sha256:[a-f0-9]{64}', prior[name]) for name in ('image_id', 'oci_id')),
         '原站点镜像标识无效。')
    runtime_id = compose_runtime_id(previous, prior)
    if not prior['gateway']:
        need(not any(path.exists() or path.is_symlink()
                     for path in (previous / 'minecraft.yml', previous / 'compose.minecraft.yml')),
             '未启用 Minecraft 的原站点不应包含托管网关配置。')
        return runtime_id, None
    need(same_document(laslog.read_map(previous / 'compose.minecraft.yml'), minecraft_compose(previous)),
         '原 Minecraft Compose 挂载或启动参数已偏离站点。')
    managed = laslog.read_map(previous / 'minecraft.yml')
    gateway = managed['laslog']['gateway']
    keyrings = []
    secrets_in_use = set()
    for segment in (gateway, gateway['binding']):
        active, keys = segment['active-digest-key-id'], segment['digest-keys']
        need(type(keys) is dict and type(active) is str and active in keys, '原 Minecraft 活动密钥无效。')
        for key_id, value in keys.items():
            key = base64.b64decode(value, validate=True)
            need(re.fullmatch(r'[A-Za-z0-9._-]{1,128}', key_id) and len(key) == 32 and key not in secrets_in_use,
                 '原 Minecraft 摘要密钥无效或不独立，拒绝重新生成。')
            secrets_in_use.add(key)
        keyrings.append({'active-digest-key-id': active, 'digest-keys': keys})
    expected = minecraft_profile(prior['activity'], keyrings=keyrings)
    check_managed('minecraft.yml', managed, expected, version)
    return runtime_id, expected


def bound_handoff(settings):
    cfg = laslog.registration(Path(settings['handoff']))
    need(all(cfg[key] == settings[name] for key, name in (
        ('ISSUER', 'issuer'), ('PUBLIC_ORIGIN', 'origin'), ('SESSION_IDLE_TIMEOUT', 'idle'),
        ('SESSION_ABSOLUTE_TIMEOUT', 'absolute'))), 'SSO 交接的签发方、LASLOG HTTPS 入口或会话期限与站点不符。')
    return cfg


def runtime_profiles(root, settings, *, admin=False, previous=None):
    # Inspect only local files here; the bundled helper owns live database checks.
    path = Path(settings['service_file'])
    parser = configparser.ConfigParser(interpolation=None, delimiters=('=',), strict=True)
    parser.optionxform = str
    with path.open(encoding='utf-8') as stream:
        parser.read_file(stream)
    need(not parser.defaults(), 'PostgreSQL 服务文件不得包含 DEFAULT 设置。')
    names = (laslog.db.BUSINESS, laslog.db.LEDGER)
    runtime = {}
    paths = []
    web, store = Path(settings['web_root']), Path(settings['storage'])
    for name in names:
        need(parser.has_section(name) and parser[name].keys() == {'host', 'port', 'dbname', 'user', 'passfile'},
             f'[{name}] 必须仅包含 host、port、dbname、user、passfile。')
        profile = parser[name]
        need(profile['host'] in ('127.0.0.1', '::1') and re.fullmatch(r'[1-9][0-9]{3,4}', profile['port'])
             and 1024 <= int(profile['port']) <= 65535, f'[{name}] 必须使用明确的回环地址和端口。')
        laslog.db.identifier(profile['user'])
        laslog.db.identifier(profile['dbname'])
        need(profile['dbname'] not in ('postgres', 'template0', 'template1'), f'[{name}] 不得指向系统库。')
        path = input_path(profile['passfile'], root)
        need(not path.is_relative_to(web) and not path.is_relative_to(store),
             '数据库私有 passfile 不得放入网页目录或作品卷。')
        if previous is not None:
            old_root, old_web = previous
            need(not path.is_relative_to(old_root) and not path.is_relative_to(old_web),
                 '数据库私有 passfile 不得放入原部署目录或原网页目录。')
        paths.append(path)
        runtime[name] = laslog.database_settings(profile)
    need(paths[0] != paths[1] and parser[names[0]]['dbname'] != parser[names[1]]['dbname']
         and parser[names[0]]['user'] != parser[names[1]]['user'],
         '业务库、台账的库名、账号和私有 passfile 必须各自独立。')
    if admin:
        name = laslog.db.ADMIN
        laslog.db.identifier(settings['ledger_owner'])
        need(parser.has_section(name) and parser[name].keys() == {'host', 'port', 'dbname', 'user', 'passfile'},
             f'生成台账初始化入口须预配 [{name}] 及其私有 passfile。')
        profile, ledger = parser[name], parser[names[1]]
        laslog.db.identifier(profile['user'])
        need(all(profile[k] == ledger[k] for k in ('host', 'port', 'dbname'))
             and len({settings['ledger_owner'], profile['user'], *(parser[n]['user'] for n in names)}) == 4,
             '台账管理员须指向同一台账，以独立登录 SET ROLE 到独立 NOLOGIN 所有者。')
        admin_path = input_path(profile['passfile'], root)
        need(admin_path not in paths and not admin_path.is_relative_to(web) and not admin_path.is_relative_to(store),
             '台账管理员须使用独立私有 passfile。')
        laslog.database_settings(profile)
    return runtime


def json_text(value):
    return json.dumps(value, ensure_ascii=False, indent=2) + '\n'


def read_json(path):
    return json.loads(path.read_text('utf-8'))


def file_digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def write_file(path, text, mode=0o600):
    fd = os.open(path, os.O_CREAT | os.O_EXCL | os.O_WRONLY, mode)
    with os.fdopen(fd, 'w', encoding='utf-8', newline='\n') as stream:
        stream.write(text)


def compose_settings(root, settings, runtime_id):
    return (f'LASLOG_IMAGE={runtime_id}\nLASLOG_UID={settings["uid"]}\nLASLOG_GID={settings["gid"]}\n'
            f'LASLOG_CONFIG_DIR={root / "config"}\nLASLOG_STORAGE={settings["storage"]}\n')


def nginx_config(release, settings):
    template = (release / 'deploy/nginx.conf.example').read_text('utf-8').split('\n', 1)[1]
    replacements = {'community.example.org': settings['origin'].removeprefix('https://'),
        '/srv/laslog/web-dist': settings['web_root'], '/etc/laslog/tls/fullchain.pem': settings['tls_cert'],
        '/etc/laslog/tls/privkey.pem': settings['tls_key']}
    return re.sub('|'.join(map(re.escape, replacements)), lambda match: replacements[match[0]], template)


def minecraft_keys(key_id):
    return {'active-digest-key-id': key_id,
            'digest-keys': {key_id: base64.b64encode(secrets.token_bytes(32)).decode('ascii')}}


def minecraft_profile(activity, *, keyrings=None):
    gateway_keys, binding_keys = keyrings if keyrings is not None else (
        minecraft_keys('gateway-v1'), minecraft_keys('binding-v1'))
    gateway = {'enabled': True, **gateway_keys, 'development-loopback-http': False,
               'login': {'enabled': True}, 'binding': {'enabled': True, **binding_keys},
               'admission': {'enabled': True}, 'execution': {'enabled': True}}
    return {'spring': {'config': {'import': 'classpath:laslog-minecraft.yml'}},
            'laslog': {'gateway': gateway, 'activity': {'enabled': activity}}}


def minecraft_compose(root):
    target = '/etc/laslog/minecraft.yml'
    return {'services': {'laslog': {
        'entrypoint': ['java', '-jar', '/opt/laslog/application.jar',
                       f'--spring.config.additional-location=file:/etc/laslog/application.yml,file:{target}'],
        'volumes': [{'type': 'bind', 'source': str(root / 'minecraft.yml'), 'target': target,
                     'read_only': True, 'bind': {'create_host_path': False}}]}}}


def manifest_web_files(release):
    result = {}
    for line in (release / 'SHA256SUMS').read_text('utf-8').splitlines():
        digest, relative = line.split('  ', 1)
        if relative.startswith('web-dist/'):
            result[relative.removeprefix('web-dist/')] = digest
    return result


def public_files(web):
    files = {}
    for path in web.rglob('*'):
        need(not path.is_symlink() and (path.is_dir() or path.is_file()), '公开目录不得包含链接或特殊文件。')
        if path.is_file():
            files[path.relative_to(web).as_posix()] = path
    return files


def publish(root, settings):
    laslog.check_package()
    source = root / 'release/web-dist'
    files = public_files(source)
    need(files.keys() == manifest_web_files(root / 'release').keys(), '网页目录必须只包含交付清单中的公开文件。')
    target = Path(settings['web_root'])
    need(not target.exists(), '拒绝覆盖已有网页目录；请先按变更流程处理现有目录。')
    target.mkdir(mode=0o700)
    try:
        for relative, path in files.items():
            dest = target / relative
            dest.parent.mkdir(parents=True, exist_ok=True)
            with path.open('rb') as data, dest.open('xb') as output:
                shutil.copyfileobj(data, output)
            dest.chmod(0o644)
        for directory, dirs, _ in os.walk(target, topdown=False):
            for name in dirs:
                (Path(directory) / name).chmod(0o755)
        target.chmod(0o755)
    except BaseException:
        shutil.rmtree(target)
        raise
    print('只发布了公开网页；请由 Nginx 管理员确认工作进程可遍历父目录并执行 nginx -t。')


def oci_identity(documents, config_id):
    """Resolve the single runnable manifest, not an attestation or an unrelated OCI index."""
    if 'index.json' not in documents:
        return config_id

    def descriptor(ref):
        digest = ref['digest']
        need(re.fullmatch(r'sha256:[a-f0-9]{64}', digest), 'OCI 描述符摘要非法。')
        raw = documents['blobs/sha256/' + digest[7:]]
        need(hashlib.sha256(raw).hexdigest() == digest[7:] and len(raw) == ref['size'], 'OCI 描述符内容不符。')
        return json.loads(raw)

    top, = json.loads(documents['index.json'])['manifests']
    target = descriptor(top)
    if 'manifests' in target:
        image, = [entry for entry in target['manifests']
                  if entry.get('annotations', {}).get('vnd.docker.reference.type') != 'attestation-manifest']
        target = descriptor(image)
    need(target['config']['digest'] == config_id, 'OCI 镜像与已核验的 Docker 配置摘要不符。')
    return top['digest']


def check_archive_digest(digest, settings):
    need(digest == settings['archive_sha256'], '镜像归档与指定 SHA-256 不符。')


def check_image_archive(source, settings):
    config_sha = settings['image_id'].removeprefix('sha256:')
    configs = {f'blobs/sha256/{config_sha}', f'{config_sha}.json'}
    documents = {}
    try:
        with tarfile.open(fileobj=source, mode='r|gz') as archive:
            for member in archive:
                if (member.name in ('manifest.json', 'index.json') or member.name in configs
                        or member.size <= 65536 and re.fullmatch('blobs/sha256/[a-f0-9]{64}', member.name)):
                    need(member.name not in documents and member.isfile() and member.size <= 65536,
                         'Docker 归档的清单或镜像配置非法。')
                    documents[member.name] = archive.extractfile(member).read()
        manifest = json.loads(documents['manifest.json'])
        config_name, = configs.intersection(documents)
        raw_config = documents[config_name]
        config = json.loads(raw_config)
        need(len(manifest) == 1 and manifest[0]['Config'] == config_name
             and 'sha256:' + hashlib.sha256(raw_config).hexdigest() == settings['image_id'] and config['os'] == 'linux'
             and config['config']['Labels']['org.laslog.jar.sha256'] == settings['jar_sha256'],
             'Docker 归档不是固定的单一 Linux 发行镜像，或其中 JAR 与发行 ZIP 不匹配。')
        tag, = manifest[0]['RepoTags']
        need(re.fullmatch(r'laslog:[a-zA-Z0-9_][a-zA-Z0-9_.-]{0,127}', tag), '归档应只含一个 LASLOG 镜像标签。')
        return tag, oci_identity(documents, settings['image_id'])
    except (tarfile.TarError, OSError, EOFError, KeyError, TypeError, ValueError) as error:
        if isinstance(error, OperatorError):
            raise
        raise OperatorError('无法读取发行 Docker 归档的 manifest.json 或镜像配置。') from None


def compose_runtime_id(root, settings):
    text = (root / 'compose.env').read_text('utf-8')
    runtime_id = text.partition('\n')[0].removeprefix('LASLOG_IMAGE=')
    need(runtime_id in (settings['image_id'], settings['oci_id']) and text == compose_settings(root, settings, runtime_id),
         'Compose 环境与站点不符；请核对镜像 ID、非 root UID/GID 与作品卷。')
    return runtime_id


def check_compose(root, settings):
    runtime_id, _ = migrated_runtime(root, settings, CONFIG_VERSION)
    return runtime_id


DOCKER = ('docker', '--host', 'unix:///var/run/docker.sock')


def docker(args, *, capture=False):
    env = {k: v for k, v in os.environ.items() if not k.startswith(('COMPOSE_', 'DOCKER_', 'LASLOG_'))}
    try:
        return subprocess.run([*DOCKER, *args], env=env, check=True, text=True, capture_output=capture).stdout
    except (OSError, subprocess.CalledProcessError):
        raise OperatorError('本机 Docker 操作失败；检查部署账号访问本机 Docker 套接字的授权和镜像状态。') from None


def check_image(settings, runtime_id):
    value = docker(('image', 'inspect', runtime_id, '--format', '{{json .}}'), capture=True)
    image = json.loads(value)
    need(image['Id'] == runtime_id and image['Os'] == 'linux'
         and (image['Config'].get('Labels') or {}).get('org.laslog.jar.sha256') == settings['jar_sha256'],
         '本机镜像 ID、Linux 平台或 JAR 摘要与发行制品不匹配。')


def p3_command(root, action, *args, database=False):
    tool = root / 'release/deploy' / ('database/laslog_db.py' if database else 'laslog.py')
    try:
        subprocess.run([sys.executable, '-E', '-s', '-B', str(tool), action, *args],
                       check=True, cwd=root / 'release')
    except subprocess.CalledProcessError:
        raise OperatorError('捆绑的 LASLOG 检查未通过；请按上方提示检查配置、数据库或服务状态。') from None


def prepare_or_start(root, settings, *, start):
    bound_handoff(settings)
    runtime_profiles(root, settings)
    args = ('--config', str(root / 'config'), '--storage', settings['storage'], '--handoff', settings['handoff'],
            '--service-file', settings['service_file'], '--psql', settings['psql'], '--ledger-id', settings['ledger_id'])
    if not start:
        need(not (root / 'config').exists(), '站点配置已存在，拒绝重新初始化。')
        p3_command(root, 'init', '--confirm', 'new-site', *args)
        return
    need((root / 'config/application.yml').is_file(), '缺少托管应用配置；已有站点请检查候选，不要重新初始化。')
    security = json.loads(docker(('info', '--format', '{{json .SecurityOptions}}'), capture=True)) or []
    need(not any('rootless' in entry or 'userns' in entry for entry in security),
         '当前 Docker UID 映射不能用于同 UID 私有绑定挂载；请使用本机未重映射的 Docker 守护进程。')
    check_image(settings, check_compose(root, settings))
    mode = 'upgrade' if any(Path(settings['storage']).iterdir()) else 'first-start'
    p3_command(root, 'preflight', '--mode', mode, *args)
    return (*compose_args(root, settings), 'up', '-d', '--wait', '--pull', 'never', '--no-build')


def upgrade_stage(root, settings, args):
    migrated_application(root, settings, bound_handoff(settings), runtime_profiles(root, settings), CONFIG_VERSION)
    options = ('--approval-stdin',) if args.approval_stdin else ()
    p3_command(root, 'upgrade-stage', '--target', str(args.target), '--storage', settings['storage'],
               '--service-file', settings['service_file'], '--psql', settings['psql'],
               '--ledger-id', settings['ledger_id'], *options)


def compose_args(root, settings):
    args = ['compose', '--env-file', str(root / 'compose.env'), '-p', 'laslog-' + settings['site'],
            '-f', str(root / 'release/deploy/compose.yml')]
    if settings['gateway']:
        args += ['-f', str(root / 'compose.minecraft.yml')]
    return args


def install_ledger(root, settings):
    need('ledger_owner' in settings, '未配置台账所有者；请查阅捆绑的 LASLOG 台账安装手册。')
    need(not (root / 'config').exists() and not any(Path(settings['storage']).iterdir()),
         '台账初始化只允许未配置且作品卷为空的新站。')
    laslog.check_package()
    bound_handoff(settings)
    runtime_profiles(root, settings, admin=True)
    services = configparser.ConfigParser(interpolation=None)
    services.read(settings['service_file'], encoding='utf-8')
    p3_command(root, 'install', '--confirm', 'clean-install', '--psql', settings['psql'],
               '--service-file', settings['service_file'], '--ledger-id', settings['ledger_id'],
               '--ledger-owner', settings['ledger_owner'], '--ledger-role', services[laslog.db.LEDGER]['user'], database=True)


def main():
    cli = argparse.ArgumentParser(description='LASLOG 本机操作；无需 LASDeploy 仓库。', allow_abbrev=False)
    commands = cli.add_subparsers(dest='action', required=True)
    for name in ('prepare', 'check', 'doctor', 'migrate'):
        command = commands.add_parser(name, allow_abbrev=False)
        if name != 'doctor':
            command.add_argument('--image', required=True)
        command.add_argument('--image-id', required=True)
        command.add_argument('--image-sha256', required=True)
        if name == 'migrate':
            command.add_argument('--previous-root', required=True)
    commands.add_parser('migrate-options', allow_abbrev=False).add_argument('--from-version', type=int, required=True)
    verify = commands.add_parser('verify-image', help='核对已加载的镜像和实际提取的 JAR 摘要', allow_abbrev=False)
    verify.add_argument('--id', required=True)
    verify.add_argument('--tag', required=True)
    verify.add_argument('--jar-sha256', required=True)
    for name in ACTIONS:
        commands.add_parser(name, allow_abbrev=False)
    stage = commands.add_parser('upgrade-stage', allow_abbrev=False, help='离线应用一个固定的数据库升级阶段')
    stage.add_argument('--target', type=int, choices=laslog.STAGE_SOURCES, required=True)
    stage.add_argument('--approval-stdin', action='store_true', help='仅 V94：从标准输入读取受保护的批准 JSON')
    commands.add_parser('install-ledger', allow_abbrev=False).add_argument(
        '--confirm', required=True, choices=['clean-install'])
    args = cli.parse_args()
    action = args.action
    start_phase = None
    try:
        need(sys.platform == 'linux', '网站部署仅支持 Linux。')
        check_account(os.geteuid(), os.getegid())
        from fcntl import LOCK_EX, LOCK_NB, flock

        entry = Path(__file__)
        release = entry.parents[1]
        root = release.parent
        need(release.name == 'release' and entry.resolve() == entry and canonical(root)
             and root.is_dir() and root.stat().st_uid == os.geteuid()
             and stat.S_IMODE(root.stat().st_mode) == 0o700,
             '发行包须置于当前账号独占的 Git 外 0700 部署根目录下，目录名为 release。')
        os.umask(0o077)
        if action == 'migrate-options':
            migrate_options(release, args.from_version)
            return 0
        if action in ('prepare', 'check', 'doctor', 'migrate'):
            need(re.fullmatch(r'sha256:[a-f0-9]{64}', args.image_id) and re.fullmatch(r'[a-f0-9]{64}', args.image_sha256),
                 '镜像 ID 或归档 SHA-256 格式无效。')
        if action in ('prepare', 'check', 'migrate'):
            setup(args, root)
            return 0
        settings = laslog.read_map(root / 'website.json')
        check_account(settings['uid'], settings['gid'])
        if action == 'verify-image':
            need(args.id in (settings['image_id'], settings['oci_id']) and args.tag == settings['image_tag']
                 and args.jar_sha256 == settings['jar_sha256'], '已加载的镜像、标签或应用 JAR 与核准包不一致。')
            return 0
        if action == 'doctor':
            doctor(args, root, settings)
            return 0
        if action == 'health':
            p3_command(root, 'health')
            return 0
        with (root / '.operator.lock').open('a') as lock:
            try:
                flock(lock, LOCK_EX | LOCK_NB)
            except BlockingIOError:
                raise OperatorError('另一网站部署操作正在运行，请勿并行执行。') from None
            validate_paths(root, settings)
            if action == 'load-image':
                archive = root / 'laslog-image.tar.gz'
                need(file_digest(archive) == settings['archive_sha256'], '本机镜像归档摘要变化，拒绝导入。')
                current = check_compose(root, settings)
                docker(('image', 'load', '-i', str(archive)))
                runtime_id = docker(('image', 'inspect', settings['image_tag'], '--format', '{{.Id}}'), capture=True).strip()
                need(runtime_id in (settings['image_id'], settings['oci_id']), '本机加载的镜像不属于已核验的发行归档。')
                check_image(settings, runtime_id)
                if runtime_id != current:
                    temporary = root / '.compose.env.new'
                    with temporary.open('x', encoding='utf-8') as stream:
                        stream.write(compose_settings(root, settings, runtime_id))
                    temporary.replace(root / 'compose.env')
            elif action == 'publish-static':
                publish(root, settings)
            elif action == 'install-ledger':
                install_ledger(root, settings)
            elif action == 'upgrade-stage':
                upgrade_stage(root, settings, args)
            elif action == 'start':
                command = prepare_or_start(root, settings, start=True)
                start_phase = 'Compose 启动或等待未确认。'
                docker(command)
                start_phase = 'Compose 已返回，但网站存活或就绪未确认。'
                p3_command(root, 'health')
                start_phase = '健康检查已通过，但启动操作未正常结束。'
            else:
                prepare_or_start(root, settings, start=False)
        return 0
    except OperatorError as error:
        print(f'失败：{error}', file=sys.stderr)
    except KeyboardInterrupt:
        print('失败：本机操作已中断。', file=sys.stderr)
    except (OSError, ValueError, KeyError, TypeError, RecursionError, configparser.Error, BadZipFile):
        print('失败：无法读取私有配置或捆绑制品，请检查权限、格式和输入文件。', file=sys.stderr)
    except laslog.Blocked:
        print('失败：捆绑 LASLOG 的输入校验不通过，请核对 release/guide/runbook.md。', file=sys.stderr)
    if start_phase is not None:
        print(f'{start_phase}已进入 Compose 启动阶段，容器可能已创建或运行。保持入口隔离；按 '
              'release/guide/runbook.md 在同一安装根和 Compose 项目检查容器及日志，必要时只停止本站。'
              '不要重新初始化或自动回退。', file=sys.stderr)
    elif action == 'start':
        print('未发起 Compose 启动；保持入口隔离，按 release/guide/runbook.md 核对前置条件。'
              '不要重新初始化。', file=sys.stderr)
    return 1


if __name__ == '__main__':
    sys.exit(main())
