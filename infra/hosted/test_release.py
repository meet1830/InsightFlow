"""Use a real Compose render and simulated image registry, SSH-free host and health probes."""
import json
import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


class ReleaseTest(unittest.TestCase):
    def test_only_current_main_can_promote_a_release(self):
        with tempfile.TemporaryDirectory() as temporary:
            tmp = Path(temporary)
            sha = "a" * 40
            env = dict(os.environ, PATH=str(tmp)+":"+os.environ["PATH"], GITHUB_SHA=sha,
                       GITHUB_REPOSITORY="meet1830/InsightFlow", LOG=str(tmp / "log"))
            for name, command in {
                "git": 'echo "$HEAD refs/heads/main"',
                "docker": """echo "$*" >> "$LOG"
if [[ $1 == image ]]; then
  echo ghcr.io/meet1830/insightflow-frontend@sha256:$(printf 'b%.0s' {1..64})
fi""",
            }.items():
                (tmp / name).write_text("#!/bin/bash\n" + command)
                (tmp / name).chmod(0o700)
            for head in ("stale", sha):
                (tmp / "log").write_text("")
                subprocess.run(["infra/hosted/publish"], cwd=ROOT, env=dict(env, HEAD=head), check=True)
                log = (tmp / "log").read_text()
                self.assertIn("insightflow.frontend=ghcr.io/meet1830/insightflow-frontend@sha256:", log)
                self.assertEqual("push ghcr.io/meet1830/insightflow-backend:stable" in log, head == sha)

    def test_release_contains_only_registry_images_and_public_web_ports(self):
        with tempfile.TemporaryDirectory() as temporary:
            tmp = Path(temporary)
            (tmp / "infra").symlink_to(ROOT / "infra")
            subprocess.run(["python3", "infra/hosted/configure.py", "--local"], cwd=tmp, check=True)
            env = dict(os.environ, BACKEND_IMAGE="example/backend:test", FRONTEND_IMAGE="example/frontend:test")
            config = subprocess.check_output([
                "docker", "compose", "--env-file", str(tmp / "secrets/trial/.env"),
                "-f", "compose.hosted.yaml", "-f", "compose.release.yaml", "config", "--format", "json"
            ], cwd=ROOT, env=env)
            services = json.loads(config)["services"]
            self.assertEqual(set(services), {"proxy","frontend","backend","redis","database","keycloak"})
            for name, service in services.items():
                self.assertNotIn("build", service)
                if name != "proxy":
                    self.assertFalse(service.get("ports"))
            self.assertEqual({p["target"] for p in services["proxy"]["ports"]}, {80,443})
            self.assertEqual(services["backend"]["environment"]["INVESTIGATION_WORKERS"], "5")

    def test_release_and_failed_health_check_restore_previous_pair(self):
        with tempfile.TemporaryDirectory() as temporary:
            tmp = Path(temporary)
            shutil.copytree(ROOT / "infra/hosted", tmp / "infra/hosted")
            (tmp / "infra/analytics").symlink_to(ROOT / "infra/analytics")
            for file in ["compose.hosted.yaml","compose.release.yaml"]:
                shutil.copy(ROOT / file, tmp)
            (tmp / "secrets/hosted").mkdir(parents=True)
            (tmp / "secrets/hosted/.env").write_text("WEB_ORIGIN=https://demo.example\n")
            env = dict(os.environ, PATH=str(tmp)+":"+os.environ["PATH"], REV="a"*64)

            def stub(name, script):
                path = tmp / name
                path.write_text("#!/bin/bash\nset -eu\n"+script)
                path.chmod(0o700)

            stub("flock","exit 0")
            stub("sleep","exit 0")
            stub("curl", """[[ $BACKEND_IMAGE != *bbbb ]] || exit 22
echo '{"status":"UP"} <div id="root">'""")
            stub("docker", """case "$*" in
  pull*) ;;
  *RepoDigests*) echo "ghcr.io/meet1830/insightflow-backend@sha256:$REV";;
  *insightflow.frontend*) echo "ghcr.io/meet1830/insightflow-frontend@sha256:$REV";;
  *insightflow.config*) infra/hosted/config-hash;;
  *"config --quiet"*) ;;
  *"up -d"*) echo "$BACKEND_IMAGE $FRONTEND_IMAGE" >> activations;;
  *) exit 2;;
esac""")

            def deploy(expected, *args):
                result = subprocess.run(["infra/hosted/deploy", *args], cwd=tmp, env=env, capture_output=True)
                self.assertEqual(result.returncode, expected, result.stderr)

            deploy(0)
            deploy(0)
            current = tmp / ".release/current"
            first = current.read_text().strip()
            self.assertEqual((tmp / "activations").read_text().splitlines(), [first])
            env["REV"] = "b"*64
            deploy(1)
            self.assertEqual((tmp / "activations").read_text().splitlines()[-1], first)
            self.assertEqual(current.read_text().strip(), first)
            deploy(1)
            self.assertEqual(len((tmp / "activations").read_text().splitlines()), 3)
            env["REV"] = "c"*64
            deploy(0)
            deploy(0,"rollback")
            self.assertEqual(current.read_text().strip(), first)


if __name__ == "__main__":
    unittest.main()
