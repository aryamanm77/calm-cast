"""Host smoke test against the actual Room-exported schema, using SQLite FTS4."""
import json
import sqlite3
import tempfile
from pathlib import Path
from time import perf_counter

root = Path(__file__).resolve().parents[1]
schema = json.loads((root/'app/schemas/app.calmcast.data.LibraryDb/2.json').read_text())['database']
with tempfile.TemporaryDirectory() as folder:
    path = Path(folder)/'test.db'
    db = sqlite3.connect(path)
    db.execute("pragma foreign_keys=on")
    for table in schema['entities']:
        name = table['tableName']
        for stmt in [table['createSql'], *[i['createSql'] for i in table.get('indices', [])], *table.get('contentSyncTriggers',[])]:
            db.execute(stmt.replace('${TABLE_NAME}',name))
    db.execute("insert into Podcast values('s','Show','Public radio','','Science','en','British','','All linked pages')")
    t = perf_counter()
    for i in range(5000):
        db.execute("insert into Episode values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                   (str(i),'s',str(i),f'Conversation {i}','Show','Publisher',f'https://example.org/{i}','','1655779200000',100000,'Gardening','Nature','Guest','','','British','Advanced','Natural'))
    insert_ms = (perf_counter()-t)*1000
    db.execute("insert into Transcript values ('1','publisher',0)")
    db.execute("insert into TranscriptSegment values ('1',100,200,'Visit the garden','')")
    db.execute("insert into PlaybackProgress values ('1',3000,45000,10000,0)")
    db.execute("insert into Favourite values ('1',10000)")
    db.commit()
    db.close()
    db = sqlite3.connect(path)
    db.execute('pragma foreign_keys=on')
    assert db.execute("select position from PlaybackProgress where id='1'").fetchone()[0] == 3000
    assert db.execute("select id from Favourite").fetchone()[0]=='1'
    t = perf_counter()
    rows = db.execute("""SELECT id FROM Episode WHERE rowid IN (select rowid from EpisodeIndex where EpisodeIndex match 'conver*')
      AND strftime('%Y',published/1000,'unixepoch')='2022' order by published,id limit 40 offset 4960""").fetchall()
    query_ms = (perf_counter()-t)*1000
    assert len(rows)==40
    assert db.execute("select id from TranscriptSegment where rowid in (select rowid from LineIndex where LineIndex match 'visit*')").fetchall()==[('1',)]
    db.execute("update Episode set title='Changed' where id='1'")
    assert db.execute("select count(*) from EpisodeIndex where EpisodeIndex match 'changed*'").fetchone()[0]==1
    db.execute("delete from Transcript where id='1'")
    assert db.execute("select count(*) from LineIndex where LineIndex match 'visit*'").fetchone()[0]==0
    assert db.execute("pragma integrity_check").fetchone()[0]=='ok'
    assert not db.execute("pragma foreign_key_check").fetchall()
    print(f'PASS • SQLite {sqlite3.sqlite_version} • 5,000 rows inserted in {insert_ms:.0f} ms • FTS and deep page {query_ms:.1f} ms • persistence, update and cascade verified')
