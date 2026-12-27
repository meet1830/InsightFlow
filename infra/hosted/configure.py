"""Generate once per installation. Keep secrets outside build contexts."""
import json
import os
import re
import secrets
import sys
import uuid
from pathlib import Path

os.umask(0o077)
local = sys.argv[1:] == ["--local"]
if local:
    origin, email = "https://localhost:28443", "operator@example.test"
elif len(sys.argv) == 3:
    origin, email = sys.argv[1:]
    hostname = r"[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"
    if not re.fullmatch(rf"https://(?:{hostname}\.)+[a-z]{{2,63}}", origin):
        sys.exit("Expected a public HTTPS origin without a path")
    if not re.fullmatch(rf"[a-z0-9._+-]+@(?:{hostname}\.)+[a-z]{{2,63}}", email):
        sys.exit("Expected a lowercase operator email")
else:
    sys.exit("Use --local or https://hostname operator@email")
directory = Path("secrets") / ("trial" if local else "hosted")
directory.mkdir(parents=True, exist_ok=True)
realm = json.loads(Path("infra/insightflow-realm.json").read_text())
realm["sslRequired"] = "external"
client = realm["clients"][0]
client["redirectUris"] = [origin + "/login/oauth2/code/keycloak"]
client["attributes"]["post.logout.redirect.uris"] = origin + "/?logout=done"
admin = realm["users"][0]
admin.update(username=email, email=email, id=str(uuid.uuid4()), lastName="Operator")
admin["credentials"][0]["value"] = "${ADMIN_PASSWORD}"
realm["users"] = [admin]
if local:
    for i in range(1, 4):
        user = f"load{i}@example.test"
        realm["users"].append(dict(admin, username=user, email=user, id=str(uuid.uuid4()),
                                   credentials=[dict(type="password", value="demo-only")]))
values = dict(WEB_ORIGIN=origin, ADMIN_EMAIL=email, ADMIN_SUBJECT=admin["id"])
for name in ("ADMIN_PASSWORD", "POSTGRES_PASSWORD", "DB_PASSWORD", "ANALYTICS_PASSWORD",
             "KC_PASSWORD", "REDIS_PASSWORD", "OIDC_CLIENT_SECRET"):
    values[name] = secrets.token_hex(32)
values["GEMINI_API_KEY"] = "offline" if local else ""
with (directory / ".env").open("x") as output:
    for key, value in values.items():
        print(f"{key}={value}", file=output)
realm_file = directory / "realm.json"
realm_file.write_text(json.dumps(realm, indent=2))
# Keycloak runs unprivileged. The realm contains placeholders only.
realm_file.chmod(0o644)
