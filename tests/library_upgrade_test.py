"""Apply the actual subtitle migration SQL to a library created using the 1.1.0 export."""
from pathlib import Path
import json
import re
import sqlite3

project = Path(__file__).resolve().parents[1]
def create_schema(version):
    db = sqlite3.connect(':memory:')
    db.execute('pragma foreign_keys=on')
    folder = project / 'app/schemas/app.calmcast.data.LibraryDb'
    schema = json.loads((folder / f'{version}.json').read_text())['database']
    for table in schema['entities']:
        name = table['tableName']
        for sql in [table['createSql'], *[i['createSql'] for i in table.get('indices', [])],
                    *table.get('contentSyncTriggers', [])]:
            db.execute(sql.replace('${TABLE_NAME}', name))
    return db

old = create_schema(2)
fresh = create_schema(3)
old.execute("insert into Podcast values('s','Show','Public radio','','Science','en','British','','Public')")
old.execute("""insert into Episode values ('e','s','g','Quiet','Show','Host','https://example.org/a.mp3','',
             0,10000,'Example','Science','','','','British','Advanced','Natural')""")
old.execute("insert into Favourite values ('e',10000)")
old.execute("insert into PlaybackProgress values ('e',2450,10000,10000,0)")
old.execute("insert into Transcript values ('e','publisher',0)")
old.execute("insert into TranscriptSegment values ('e',1500,3000,'Good morning','')")
old.execute("insert into SynchronizationState values ('feed','v1','yesterday','page2',1000)")
code = (project / 'app/src/main/java/app/calmcast/data/Database.kt').read_text()
migration = code.split('val subtitleMigration =', 1)[1].split('val migration =', 1)[0]
for sql in re.findall(r'db\.execSQL\(\s*"([^"]+)"\s*\)', migration):
    old.execute(sql)
for table in ('Episode', 'Transcript', 'SynchronizationState'):
    assert old.execute(f'pragma table_info({table})').fetchall() == fresh.execute(f'pragma table_info({table})').fetchall()
assert old.execute('select website,subtitleLinks from Episode').fetchone() == ('','')
assert old.execute('select timed from Transcript').fetchone() == (1,)
assert old.execute("select count(*) from LineIndex where LineIndex match 'morning'").fetchone() == (1,)
assert old.execute('select id from Favourite').fetchone() == ('e',)
assert old.execute('select position from PlaybackProgress').fetchone() == (2450,)
assert old.execute('select * from SynchronizationState').fetchone() == ('feed', None, None, 'page2', 0)
assert not old.execute('pragma foreign_key_check').fetchall()
print("PASS • version 2 → 3 • schema, timestamps, favourites, progress, text index and feed refresh")
migration = code.split('val badgeMigration =', 1)[1].split('val subtitleMigration =', 1)[0]
for sql in re.findall(r'db\.execSQL\(\s*"([^"]+)"\s*\)', migration):
    old.execute(sql)
fresh = create_schema(4)
for (table,) in fresh.execute("SELECT name FROM sqlite_master WHERE type='table'"):
    assert old.execute(f'pragma table_info("{table}")').fetchall() == fresh.execute(f'pragma table_info("{table}")').fetchall(),table
assert old.execute('select id from Favourite').fetchone() == ('e',)
assert old.execute('select position from PlaybackProgress').fetchone() == (2450,)
assert old.execute('select line from TranscriptSegment').fetchone() == ('Good morning',)
assert old.execute('select offersCC from Episode').fetchone() == (0,)
assert old.execute("pragma integrity_check").fetchone() == ("ok",)
assert not old.execute('pragma foreign_key_check').fetchall()
print("PASS • version 3 → 4 • schema, captions, favourites and progress preserved")
