"""An end-to-end maximum import plus two independent interactive readers."""
from concurrent.futures import ThreadPoolExecutor
from decimal import Decimal
from math import ceil
import threading
import time
import uuid

from .journeys import exported, summary
from .local import require

MAX_BYTES = 5 * 1024 * 1024
ROWS = 2000


def statement():
    content = bytearray(b'date,title,amount,padding1,padding2\n')
    # Exact supported byte boundary, including the header. Unmapped columns are
    # deliberately populated to exercise the parser and encrypted object paths.
    for index in range(ROWS):
        amount = Decimal(100 + index) / 100
        prefix = f'2024-02-01,Purchase {index},-{amount:.2f},'.encode()
        size = MAX_BYTES - len(content) if index == ROWS - 1 else MAX_BYTES // ROWS
        padding = size - len(prefix) - 2001
        require(0 <= padding <= 2000, 'Invalid synthetic padding')
        content.extend(prefix + b'x' * 1999 + b',' + b'y' * padding + b'\n')
    require(len(content) == MAX_BYTES, 'Invalid statement length')
    return bytes(content)


def upload(actor, area, account, payload):
    boundary = 'qualification-' + uuid.uuid4().hex
    form = (f'--{boundary}\r\nContent-Disposition: form-data; name="accountId"\r\n\r\n{account}\r\n'
            f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="fixture.csv"\r\n'
            'Content-Type: text/csv\r\n\r\n').encode() + payload + f'\r\n--{boundary}--\r\n'.encode()
    return actor.post(area + '/imports', form, content_type='multipart/form-data; boundary=' + boundary,
                      expected=[202])['id']


def percentiles(samples):
    ordered = sorted(samples)
    require(len(samples) > 0, 'No latency observations')
    return {'samples': len(samples), **{'p' + str(p): round(ordered[ceil(len(samples) * p / 100) - 1], 1)
                                      for p in (50, 95, 99)}}


def interactive(actor, area, stop):
    samples = []
    requests = ('/accounts', '/reports/summary?from=2024-02-01&to=2024-02-29',
                '/transactions?limit=25', '/transactions?q=groceries&limit=25')
    while not stop.is_set():
        start = time.monotonic()
        actor.get(area + requests[len(samples) % len(requests)])
        samples.append((time.monotonic() - start) * 1000)
        stop.wait(1.5)
    return samples


def maximum_csv(owner, member, third):
    run = owner.run
    require('household' in run.data and 'personal' in run.data, 'Run the financial journeys first')
    area = member.area('PERSONAL')
    bank = member.account(area, 'Statement account')
    categories = member.categories(area)
    payload = statement()
    stop = threading.Event()
    with ThreadPoolExecutor(max_workers=2) as pool:
        # The scale runner supplies its own 20 readers and writers.
        readers = [pool.submit(interactive, actor, '/workspaces/' + run.data[kind]['workspace'], stop)
                   for actor, kind in ((owner, 'personal'), (third, 'household'))] if third else []
        try:
            start = time.monotonic()
            job = upload(member, area, bank, payload)
            path = area + '/imports/' + job
            first = time.monotonic()
            mapping = {'columns': {'headerRow': True, 'delimiter': 'COMMA', 'dateColumn': 0,
                                   'dateFormat': 'YYYY_MM_DD', 'descriptionColumn': 1,
                                   'amountMode': 'SIGNED', 'amountColumn': 2, 'decimalSeparator': 'DOT'},
                       'incomeCategoryId': categories['INCOME'], 'expenseCategoryId': categories['EXPENSE']}
            headers = member.request('GET', path)[1]
            member.request('PUT', path + '/mapping', mapping, etag=headers['ETag'], expected=[202])
            preview = member.wait(path, ['READY'])
            page = member.get(path + '/rows')
            ready = time.monotonic()
            require(len(page['items']) == 50 and page['nextCursor'], 'Incomplete preview page')
            require(preview['totalRows'] == preview['toImport'] == ROWS and preview['needsReviewRows'] == 0,
                    'Preview controls differ')
            member.position(area, bank, '0.00')
            print('Maximum CSV preview ready in %.2fs, no money posted' % (ready - start), flush=True)
            headers = member.request('GET', path)[1]
            acknowledgement = {'acknowledgedCounts': {'import': ROWS, 'skip': 0, 'link': 0}}
            key = str(uuid.uuid4())
            commit_start = time.monotonic()
            for _ in range(2):
                member.post(path + '/commit', acknowledgement, key=key, etag=headers['ETag'], expected=[202])
            saved = member.wait(path, ['COMPLETED'], seconds=900)
            committed = time.monotonic()
            require(saved['importedRows'] == saved['processedRows'] == ROWS and saved['failedRows'] == 0,
                    'Unexpected committed counts')
        finally:
            stop.set()
        latencies = [future.result() for future in readers]
    member.position(area, bank, '-21990.00')
    summary(member, area, '0.00', '21990.00')
    rows = exported(member, owner, area, 'TRANSACTIONS', '0.00', '21990.00')
    require(len(rows) == len({r['event_id'] for r in rows}) == ROWS, 'Import replay or missing rows')
    require({(r['title'], Decimal(r['recorded_amount'])) for r in rows} ==
            {(f'Purchase {i}', Decimal(100 + i) / 100) for i in range(ROWS)}, 'Unexpected CSV values')
    controls = {'csvBytes': len(payload), 'rows': saved['importedRows'], 'previewIncludingUploadMs':
                round((ready - start) * 1000), 'mappingThroughPreviewMs': round((ready - first) * 1000),
                'commitMs': round((committed - commit_start) * 1000), 'position': '-21990.00',
                'interactiveReaderMs': [percentiles(samples) for samples in latencies],
                'under60Seconds': ready - start <= 60}
    return {'workspace': area.split('/')[-1], 'account': bank}, controls
