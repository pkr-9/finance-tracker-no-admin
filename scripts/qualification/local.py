"""Verified loopback HTTPS, independent cookie sessions and local-only mail delivery."""
import http.client
import http.cookiejar
import json
import re
import secrets
import socket
import ssl
import threading
import time
import urllib.error
import urllib.request
import uuid
from collections import Counter

from ops.common import atomic_json, compose, load_context, run, sha256, ROOT

ORIGIN = 'https://app.finance.test:8443'
API = 'https://api.finance.test:8443/api/v1'


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


class Loopback(http.client.HTTPSConnection):
    def connect(self):
        require(self.host == 'api.finance.test' and self.port == 8443, 'Unexpected HTTPS destination')
        self._create_connection = lambda address, *args, **kw: socket.create_connection(
            ('127.0.0.1', 8443), *args, **kw)
        super().connect()


class LocalHTTPS(urllib.request.HTTPSHandler):
    def https_open(self, request):
        return self.do_open(Loopback, request, context=self._context)


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        raise RuntimeError('Unexpected redirection from rehearsal API')


class Rehearsal:
    def __init__(self, context, *, at_capacity=False):
        self.directory, self.info = load_context(context)
        self.ca = ssl.create_default_context(cafile=str(self.directory / 'browser-ca.crt'))
        self.private = self.directory / 'm21-fixture.json'
        self.statuses = Counter()
        self.status_lock = threading.Lock()
        self.api_id = self.container('api')
        self.container('frontend')
        require(compose(self.directory, 'port', 'proxy', '8443').decode().strip() == '127.0.0.1:8443',
                'This rehearsal must own the loopback HTTPS port')
        self.schema = self.controls('SELECT max(version::numeric) FROM flyway_schema_history WHERE success')
        require(self.schema == '21', 'Expected V21')
        if not self.private.exists():
            require(self.controls('SELECT count(*) FROM identity_users') == '0',
                    'Create a new, empty M21 rehearsal. Existing contexts cannot be adopted.')
            atomic_json(self.private, {'project': self.info['project'], 'run': uuid.uuid4().hex, 'people': {},
                                       'candidate': self.artifact()})
        self.data = json.loads(self.private.read_text(encoding='utf-8'))
        require(self.data['project'] == self.info['project'], 'Fixture does not belong to this project')
        require(self.data.get('candidate') == self.artifact(), 'Candidate changed. Use a fresh rehearsal.')
        # Compose starts the proxy before the JVM has necessarily become ready.
        # Only retry the public preflight, never a measured request.
        client = Session(self)
        deadline = time.monotonic() + 120
        while True:
            service, _ = client.request('GET', '/service-info', expected=[200, 502, 503])
            if isinstance(service, dict) and 'environment' in service:
                break
            require(time.monotonic() < deadline, 'Rehearsal API did not become ready')
            time.sleep(2)
        require(service['environment'] == 'local' and service['registrationOpen'] is (not at_capacity),
                'Unexpected local registration state')
        self.service = service

    def container(self, service):
        container = compose(self.directory, 'ps', '--status', 'running', '-q', service).decode().strip()
        require(re.fullmatch('[0-9a-f]{12,64}', container), 'Missing running ' + service)
        image = run(['docker', 'inspect', '--format', '{{.Image}}', container]).decode().strip()
        require(image == self.info[service + 'Image'], 'Unrecorded candidate image')
        return container

    def controls(self, statement):
        return compose(self.directory, 'exec', '-T', '-e', 'PGPASSFILE=/run/secrets/backup.pgpass',
                       'postgres', 'psql', '-XqAt', '-v', 'ON_ERROR_STOP=1', '-U', 'finance_backup',
                       '-d', 'finance', '-c', statement).decode().strip()

    def token(self, email, fragment):
        def mail(path):
            code = ("import urllib.request; print(urllib.request.urlopen("
                    "'http://127.0.0.1:8025/api/v1/" + path + "',timeout=10).read().decode())")
            return json.loads(run(['docker', 'run', '--rm', '--network', 'container:' + self.api_id,
                                   '--entrypoint', 'python3', self.info['toolsImage'], '-c', code]))

        deadline = time.monotonic() + 120
        while time.monotonic() < deadline:
            for item in mail('messages')['messages']:
                if not any(to.get('Address') == email for to in item['To']):
                    continue
                require(re.fullmatch('[a-zA-Z0-9-]+', item['ID']), 'Unexpected local mail identifier')
                body = mail('message/' + item['ID'])['Text']
                match = re.search(re.escape(fragment) + r'#token=([A-Za-z0-9_-]{43})', body)
                if match:
                    return match.group(1)
            time.sleep(2)
        raise RuntimeError('Local verification or invitation email timed out')

    def identity(self, label):
        browser = Session(self)
        people = self.data['people']
        if label not in people:
            name = 'qa_' + self.data['run'][:10] + '_' + label
            people[label] = {'name': name, 'email': name + '@example.invalid',
                             'password': secrets.token_urlsafe(24) + '7!'}
            self.save()
        person = people[label]
        browser.email = person['email']
        if not person.get('registered'):
            browser.post('/auth/register', {
                'email': browser.email, 'password': person['password'], 'username': person['name'],
                'displayName': 'Fixture ' + label, 'adultAttested': True,
                'acceptedTermsVersion': self.service['termsVersion'],
                'acceptedPrivacyVersion': self.service['privacyVersion']})
            person['registered'] = True
            self.save()
        if not person.get('verified'):
            browser.post('/auth/email-verification', {'token': self.token(browser.email, '/verify-email')})
            person['verified'] = True
            self.save()
        browser.post('/auth/login', {'identifier': browser.email, 'password': person['password']})
        browser.user = browser.get('/profile')['id']
        require(any(c.name.startswith('__Host-') and c.secure and not c.domain_specified
                    and c.path == '/' and c.has_nonstandard_attr('HttpOnly')
                    and c.get_nonstandard_attr('SameSite') == 'Lax' for c in browser.cookies),
                'Session cookie protection missing')
        return browser

    def save(self):
        atomic_json(self.private, self.data)

    def artifact(self):
        return {k: self.info[k] for k in ('project', 'apiImage', 'frontendImage', 'activeRelease', 'jarSha256')} | {
            'schema': self.schema, 'contractSha256': sha256(ROOT / 'contracts/openapi.json')}


class Session:
    def __init__(self, rehearsal):
        self.run = rehearsal
        self.cookies = http.cookiejar.CookieJar()
        self.interactive = False
        self.client = urllib.request.build_opener(urllib.request.ProxyHandler({}), LocalHTTPS(context=rehearsal.ca),
                                                  NoRedirect(), urllib.request.HTTPCookieProcessor(self.cookies))

    def request(self, method, path, body=None, *, expected=None, key=None, etag=None, content_type=None):
        headers = {'Origin': ORIGIN}
        if self.interactive:
            headers['X-User-Activity'] = '1'
        if method != 'GET':
            headers['X-CSRF-TOKEN'] = self.get('/auth/csrf')['token']
            headers['Idempotency-Key'] = key or str(uuid.uuid4())
            if etag:
                headers['If-Match'] = etag
        if body is not None:
            headers['Content-Type'] = content_type or 'application/json'
            if content_type is None:
                body = json.dumps(body).encode()
        req = urllib.request.Request(API + path, data=body, headers=headers, method=method)
        try:
            response = self.client.open(req, timeout=65)
        except urllib.error.HTTPError as exc:
            response = exc
        with response:
            raw = response.read()
            status = response.status
            with self.run.status_lock:
                self.run.statuses[status] += 1
            data = json.loads(raw) if raw and 'json' in response.headers.get('Content-Type', '') else raw
            if status not in (expected or (200, 201, 202, 204)):
                code = data.get('code', '') if isinstance(data, dict) else ''
                safe = re.sub('[0-9a-f-]{36}', '{id}', path.split('?')[0])
                raise RuntimeError(f'{method} {safe} HTTP {status} {code}')
            return data, response.headers

    def get(self, path, **kwargs):
        return self.request('GET', path, **kwargs)[0]

    def post(self, path, body=None, **kwargs):
        return self.request('POST', path, body, **kwargs)[0]

    def wait(self, path, states, seconds=120):
        deadline = time.monotonic() + seconds
        while time.monotonic() < deadline:
            value = self.get(path)
            if value['status'] in states:
                return value
            require(value['status'] not in ('FAILED', 'CANCELLED', 'PARTIAL', 'EXPIRED', 'REVIEW_REQUIRED'),
                    'Unexpected job outcome ' + value['status'])
            time.sleep(1)
        raise RuntimeError('Job timed out')

    def area(self, kind):
        return '/workspaces/' + self.post('/workspaces', {
            'kind': kind, 'name': 'Qualification ' + kind.lower(), 'timezone': 'Asia/Kolkata'})['id']

    def account(self, area, name, opening='0.00', kind='BANK'):
        return self.post(area + '/accounts', {'name': name, 'type': kind, 'openingBalance': opening,
                                              'openingDate': '2024-01-01'})['id']

    def position(self, area, account, expected):
        actual = self.get(area + '/accounts/' + account)['position']
        require(actual == expected, f'Expected position {expected}, got {actual}')

    def categories(self, area):
        return {c['applicableTo']: c['id'] for c in self.get(area + '/categories') if c['defaultCategory']}
