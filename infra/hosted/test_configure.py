import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


class ConfigurationTest(unittest.TestCase):
    def test_hosted_identity_and_required_secrets(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            (directory / "infra").symlink_to(ROOT / "infra")
            generate = [sys.executable, "infra/hosted/configure.py"]
            email = "operator@example.test"
            for bad in ("http://example.test", "https://example.test/redirect"):
                self.assertNotEqual(subprocess.run(generate + [bad, email], cwd=tmp,
                                                   capture_output=True).returncode, 0)
            origin = "https://portfolio.example.test"
            subprocess.run(generate + [origin, email], cwd=tmp, check=True)
            hosted = directory / "secrets/hosted"
            env = hosted / ".env"
            values = dict(line.split("=", 1) for line in env.read_text().splitlines())
            self.assertEqual(env.stat().st_mode & 0o077, 0)
            self.assertEqual(values["GEMINI_API_KEY"], "")
            realm = json.loads((hosted / "realm.json").read_text())
            self.assertNotIn("demo-only", json.dumps(realm))
            self.assertEqual(len(realm["users"]), 1)
            admin = realm["users"][0]
            self.assertEqual(admin["email"], email)
            self.assertEqual(admin["id"], values["ADMIN_SUBJECT"])
            self.assertEqual(admin["credentials"][0]["value"], "${ADMIN_PASSWORD}")
            self.assertEqual(realm["clients"][0]["redirectUris"],
                             [origin + "/login/oauth2/code/keycloak"])
            self.assertNotEqual(subprocess.run(generate + [origin, email], cwd=tmp,
                                               capture_output=True).returncode, 0)


if __name__ == "__main__":
    unittest.main()
