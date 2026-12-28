#!/usr/bin/env python3
"""
Charge les listes anti-pubs HaGeZi dans Cloudflare Zero Trust (filtre DNS « Thousand Labs »)
et met à jour les règles de blocage. Lancé chaque semaine par GitHub Actions.

Limites de l'offre gratuite : 100 listes de 1 000 domaines. On en utilise 98 au maximum.
"""
import json
import os
import sys
import time
import urllib.error
import urllib.request

ACCOUNT = os.environ["CF_ACCOUNT_ID"]
TOKEN = os.environ.get("CF_API_TOKEN", "").strip()
API = f"https://api.cloudflare.com/client/v4/accounts/{ACCOUNT}/gateway"
PREFIX = "Kairoseki "
MAX_LISTS = 98
PER_LIST = 1000
LISTS_PER_RULE = 10

# Ordre de priorité : les contournements d'abord (petite liste), puis les publicités et le pistage.
SOURCES = [
    "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/doh-onlydomains.txt",
    "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/light-onlydomains.txt",
]


def call(method, path, body=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(API + path, data=data, method=method, headers={
        "Authorization": f"Bearer {TOKEN}", "Content-Type": "application/json",
    })
    for attempt in range(5):
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                return json.load(r)["result"]
        except urllib.error.HTTPError as e:
            if e.code == 429 and attempt < 4:
                time.sleep(15)
                continue
            raise RuntimeError(f"{method} {path} : HTTP {e.code} {e.read().decode()[:300]}")


def valid(d):
    return 0 < len(d) <= 253 and "." in d and ".." not in d and all(c.isalnum() or c in ".-" for c in d)


def collect():
    seen, ordered = set(), []
    for url in SOURCES:
        with urllib.request.urlopen(url, timeout=120) as r:
            for raw in r.read().decode().splitlines():
                d = raw.strip().lower().rstrip(".")
                if not d or d.startswith("#") or not valid(d) or d in seen:
                    continue
                seen.add(d)
                ordered.append(d)
    # un domaine déjà couvert par un domaine parent est inutile (la règle couvre les sous-domaines)
    def covered(d):
        parts = d.split(".")
        return any(".".join(parts[i:]) in seen for i in range(1, len(parts) - 1))
    kept = [d for d in ordered if not covered(d)]
    return kept[: MAX_LISTS * PER_LIST]


def main():
    if not TOKEN:
        print("::warning::Secret CF_API_TOKEN absent : rien n'a été envoyé à Cloudflare.")
        return 0
    domains = collect()
    chunks = [domains[i:i + PER_LIST] for i in range(0, len(domains), PER_LIST)]
    existing = {l["name"]: l for l in call("GET", "/lists?type=DOMAIN") or [] if l["name"].startswith(PREFIX)}
    ids = []
    for n, chunk in enumerate(chunks, 1):
        name = f"{PREFIX}{n:02d}"
        body = {"name": name, "description": "Pubs et pistage (HaGeZi), mise à jour automatique.",
                "items": [{"value": d} for d in chunk]}
        if name in existing:
            call("PUT", f"/lists/{existing[name]['id']}", body)
            ids.append(existing[name]["id"])
        else:
            body["type"] = "DOMAIN"
            ids.append(call("POST", "/lists", body)["id"])
    # anciennes listes en trop : vidées (elles ne servent plus)
    for name, l in existing.items():
        if int(name[len(PREFIX):] or 0) > len(chunks):
            call("PUT", f"/lists/{l['id']}", {"name": name, "items": []})

    rules = {r["name"]: r for r in call("GET", "/rules") or [] if r["name"].startswith(PREFIX)}
    groups = [ids[i:i + LISTS_PER_RULE] for i in range(0, len(ids), LISTS_PER_RULE)]
    for g, group in enumerate(groups, 1):
        name = f"{PREFIX}pubs {g:02d}"
        traffic = " or ".join(f"any(dns.domains[*] in ${i.replace('-', '')})" for i in group)
        body = {"name": name, "description": "Blocage des publicités et du pistage (listes Kairoseki).",
                "action": "block", "enabled": True, "filters": ["dns"], "precedence": 2000 + g, "traffic": traffic}
        if name in rules:
            call("PUT", f"/rules/{rules[name]['id']}", body)
        else:
            call("POST", "/rules", body)
    print(f"{len(domains)} domaines chargés dans {len(chunks)} listes, {len(groups)} règles de blocage.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
