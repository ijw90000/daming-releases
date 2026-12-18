#!/usr/bin/env python3
"""部署 daming-hq-api Worker，keep_bindings 保 HQ_TOKEN secret + HQ_KV，勿用 cf.py PUT-WORKER。"""
import json, sys, urllib.request, urllib.error
sys.path.insert(0, "/opt/muse/skills/custom-connector-setup/bin")
from dynamic_credentials import add_surrogate_to_request, read_json_response
ACCT="50f145f931b4758dbeba3cdffe104b61"; SCRIPT="daming-hq-api"
script=open("/home/hatch/workspace/daming-hq/worker/hq-api.js","rb").read()
metadata={"main_module":"index.js","keep_bindings":["secret_text","kv_namespace"]}
boundary="----hqworkerboundary7d4a6d2b"
parts=[]
for name,fn,data,ct in [("metadata",None,json.dumps(metadata).encode(),"application/json"),
                        ("index.js","index.js",script,"application/javascript+module")]:
    disp=f'Content-Disposition: form-data; name="{name}"'+(f'; filename="{fn}"' if fn else "")
    parts.append(b"--"+boundary.encode()+b"\r\n"+disp.encode()+b"\r\nContent-Type: "+ct.encode()+b"\r\n\r\n"+data+b"\r\n")
parts.append(b"--"+boundary.encode()+b"--\r\n")
req=urllib.request.Request(f"https://api.cloudflare.com/client/v4/accounts/{ACCT}/workers/scripts/{SCRIPT}",
    data=b"".join(parts),method="PUT")
req.add_header("Content-Type",f"multipart/form-data; boundary={boundary}")
add_surrogate_to_request(req,"custom.cloudflare",allowed_hosts=["api.cloudflare.com"])
class NR(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*a): raise RuntimeError("redirect refused")
try:
    with urllib.request.build_opener(NR()).open(req,timeout=120) as r:
        print(r.status, json.dumps(read_json_response(r))[:500])
except urllib.error.HTTPError as e:
    print(e.code, e.read().decode(errors="replace")[:1000]); sys.exit(1)
