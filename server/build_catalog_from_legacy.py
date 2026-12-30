#!/usr/bin/env python3
"""One-off migration: builds catalog.json from the legacy SafeBrowserResources
HTML category pages + list_news.json / list_nonews.json.

Usage: python3 build_catalog_from_legacy.py <dir-with-downloaded-legacy-files> <out.json>
"""
import json, re, sys, os
from urllib.parse import urlparse

def norm(h):
    h = h.strip().lower()
    return h[4:] if h.startswith("www.") else h

def main(src, out):
    rd = lambda f: open(os.path.join(src, f), encoding="utf-8").read()
    news_hosts = {norm(x["host"]) for x in json.loads(rd("list_news.json"))}
    nonews_hosts = {norm(x["host"]) for x in json.loads(rd("list_nonews.json"))}
    news_only = news_hosts - nonews_hosts

    categories, site_hosts = [], set()
    for cid, cname in re.findall(r'href="\./(\w+)\.html">([^<]+)<', rd("index.html")):
        sites = []
        for url, name in re.findall(r'<a class="grid-item" href="([^"]+)"[^>]*>([^<]+)<', rd(cid + ".html")):
            sites.append({"name": name.strip(), "url": url.strip()})
            site_hosts.add(norm(urlparse(url).hostname or ""))
        cat = {"id": cid, "name": cname.strip()}
        if cid == "news":
            cat["news"] = True
        cat["sites"] = sites
        categories.append(cat)

    hosts = []
    for h in sorted((news_hosts | nonews_hosts) - site_hosts):
        if not h:
            continue
        hosts.append({"host": h, "news": True} if h in news_only else {"host": h})

    catalog = {"schema": 1, "categories": categories, "hosts": hosts}
    with open(out, "w", encoding="utf-8") as f:
        json.dump(catalog, f, ensure_ascii=False, indent=2)
    print(f"{len(categories)} categories, {sum(len(c['sites']) for c in categories)} sites, {len(hosts)} extra hosts")

if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
