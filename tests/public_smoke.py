"""Fetch only metadata and one supported publisher VTT for the opt-in JVM smoke test."""
import pathlib
import sys
import urllib.request
import xml.etree.ElementTree as ET

folder = pathlib.Path(sys.argv[1])
folder.mkdir(parents=True, exist_ok=True)
feeds = [
    "https://podcasts.files.bbci.co.uk/p02pc9tn.rss",
    "https://feeds.megaphone.fm/darknetdiaries",
    "https://feeds.simplecast.com/JGE3yC0V",
]

def read(url, limit):
    if not url.startswith("https://"):
        raise ValueError("HTTPS only")
    request = urllib.request.Request(url, headers={"User-Agent": "CalmCast/1.0 (metadata checks)"})
    with urllib.request.urlopen(request, timeout=60) as response:
        data = response.read(limit+1)
        if len(data) > limit or not response.url.startswith('https://'):
            raise ValueError("Unexpected response")
        return data

for url in feeds:
    data = read(url,48*1024*1024)
    name = url[8:].replace('/','_')
    (folder/name).write_bytes(data)
    if name.endswith("darknetdiaries"):
        if b'<!DOCTYPE' in data.upper():
            raise ValueError("Unexpected DTD")
        captions = [t.get('url') for t in ET.fromstring(data).iter()
                    if t.tag.endswith('}transcript') and t.get('type')=='text/vtt' and
                    t.get('url','').startswith('https://f.prxu.org/')]
        if not captions:
            raise RuntimeError("No VTT on the expected host. Check the publisher feed.")
        (folder/(name+'.vtt')).write_bytes(read(captions[0],8*1024*1024))
    print(name, len(data))
