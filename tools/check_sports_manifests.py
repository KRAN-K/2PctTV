#!/usr/bin/env python3
"""Check configured, authorized DASH manifest URLs for HTTP reachability."""
import json
import sys
import urllib.error
import urllib.request
from pathlib import Path

CONFIG=Path(__file__).resolve().parents[1]/"app/src/main/assets/channels.json"
UA="Mozilla/5.0 (compatible; 2PctTV-ManifestHealth/1.0)"

def main():
    try:
        config=json.loads(CONFIG.read_text(encoding="utf-8"))
    except Exception as exc:
        print(f"FAIL | config | {exc}",file=sys.stderr)
        return 2
    checked=failed=skipped=0
    for channel in config.get("channels",[]):
        name=channel.get("name",channel.get("id","unnamed"))
        url=channel.get("url")
        if not channel.get("enabled",True) or not url:
            print(f"SKIP | {name} | no enabled authorized URL configured")
            skipped+=1
            continue
        request=urllib.request.Request(url,headers={"User-Agent":UA,"Accept":"application/dash+xml,*/*"})
        try:
            with urllib.request.urlopen(request,timeout=15) as response:
                ok=200<=response.status<300
                print(f'{"PASS" if ok else "FAIL"} | {name} | HTTP {response.status}')
                failed+=not ok
        except urllib.error.HTTPError as exc:
            print(f"FAIL | {name} | HTTP {exc.code}")
            failed+=1
        except Exception as exc:
            print(f"FAIL | {name} | {type(exc).__name__}: {exc}")
            failed+=1
        checked+=1
    print(f"Summary: {checked} checked, {failed} failed, {skipped} skipped")
    return 1 if failed else 0

if __name__=="__main__":
    raise SystemExit(main())
