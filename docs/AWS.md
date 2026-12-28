# InsightFlow on Lightsail

This is the F028 operator runbook. The Sydney deployment is live at [InsightFlow](https://insight-flow.duckdns.org/). See the [F028 record](features/F028-aws-deployment.md) for verification and pending recovery checks. No credentials belong in Git. Start with a clean checkout at the release revision. Keep a protected local copy of Terraform state, the operator key and the server's secrets directory. Use the same Terraform working directory for updates and teardown.

## 1. Verify locally

Use Terraform 1.13.5, AWS CLI v2 with Free Tier commands, Python 3.10+, Docker Compose 2.24.4+ and OpenSSH. Commands start at the repository root. The AWS provider lock is checked in. Mock tests create no cloud resources.

```sh
terraform -chdir=infra/terraform init -backend=false -lockfile=readonly
terraform -chdir=infra/terraform fmt -check
terraform -chdir=infra/terraform validate
terraform -chdir=infra/terraform test
python3 -B infra/terraform/test_preflight.py
python3 infra/hosted/test_configure.py
python3 infra/hosted/test_release.py
```

## 2. Prepare the account and release

Use a dedicated AWS CLI profile called insightflow with temporary credentials where available. Check the intended account in the AWS console. The default profile is for another project in the same account. The read-only checks need STS identity, freetier:GetAccountPlanState, lightsail:GetBundles and lightsail:GetBlueprints. Provisioning additionally needs Lightsail management permissions for the named resources. Never paste access keys or session tokens into chat.

For this account, leave the existing banking-app identity unchanged. An account administrator can grant the dedicated console identity the [read-only preflight policy](../infra/terraform/preflight-policy.json) and AWS managed SignInLocalDevelopmentAccess. Use MFA and [AWS CLI browser sign-in](https://docs.aws.amazon.com/cli/latest/userguide/cli-configure-sign-in.html) to obtain temporary credentials. Select ap-southeast-2. Run this from the repository root before creating Terraform inputs. Replace the sample ID with the intended account ID from the console.

```sh
aws login --profile insightflow
python3 infra/terraform/preflight.py --profile insightflow --account-id 123456789012
```

The preflight policy grants no resource changes. Review provisioning permissions separately before apply. Do not attach these policies to the existing application user.

Generate a dedicated passphrase-protected SSH key if one does not exist.

```sh
ssh-keygen -t rsa -b 4096 -f ~/.ssh/insightflow
```

Create the ignored file `infra/terraform/terraform.tfvars.json` with the actual 12-digit account ID, the current public IPv4 of the operator and the complete single-line contents of the .pub file. Example values below are placeholders.

```json
{
  "account_id": "123456789012",
  "operator_ipv4": "192.0.2.15",
  "ssh_public_key": "ssh-rsa REPLACE_WITH_PUBLIC_KEY operator"
}
```

```sh
export AWS_PROFILE=insightflow
cd infra/terraform
python3 preflight.py --profile "$AWS_PROFILE"
terraform plan -out=demo.tfplan
terraform show demo.tfplan
cd ../..
```

Stop on any failed check. Verify the [Free plan state](https://docs.aws.amazon.com/cli/latest/reference/freetier/get-account-plan-state.html), remaining balance, expiry, actual Sydney bundle and effective cost. Budget for other AWS usage, configure alerts and set a shutdown date before either expiry or credit exhaustion. The script reads the catalog and account. It is separate from Terraform and does not enforce a spending ceiling. Expect five additions on first apply, covering an imported public key, one Ubuntu 24.04 instance, its firewall, a static IP and its attachment. Review any replacement carefully because PostgreSQL lives on the instance disk.

On GitHub, protect main and restrict package write access. Enable the repository Actions variable `PUBLISH_INSIGHTFLOW=true` when ready to publish. A push to main after enablement runs verification, the smoke test and infrastructure checks before publishing linux/amd64 images to GHCR. The two packages are ghcr.io/meet1830/insightflow-frontend and ghcr.io/meet1830/insightflow-backend. The backend stable tag identifies a pair by recording the frontend digest. Verify successful publication before starting the paid server clock. Manage package retention and check registry costs separately. A fork needs its own registry namespace in the host deploy script.

## 3. Provision and configure once

Only after review and authorization, apply the saved plan. These steps create billable resources.

```sh
terraform -chdir=infra/terraform apply demo.tfplan
IP=$(terraform -chdir=infra/terraform output -raw public_ipv4)
```

Point the chosen DuckDNS hostname at that IPv4 address and verify public DNS. Verify the SSH host key against a trusted Lightsail console source before adding it to known_hosts. Check that SSH is limited to the chosen /32. If the operator IP changes update the input and review a fresh plan. The installer uses strict SSH host verification, waits for cloud-init, and transfers only an explicit list of configuration files.

```sh
infra/hosted/install "$IP" ~/.ssh/insightflow
ssh -i ~/.ssh/insightflow "ubuntu@$IP"
sudo -i
cd /opt/insightflow
python3 infra/hosted/configure.py https://your-host.duckdns.org operator@example.test
```

If cloud-init reports an error, inspect the host logs before installation. The original Lightsail wrapper ran the appended script under /bin/sh and rejected Bash pipefail. Only for that specific failure, after verifying the host key, repair with `ssh -i ~/.ssh/insightflow "ubuntu@$IP" 'sudo sh -s && sudo touch /opt/insightflow/.bootstrap-repaired' < infra/terraform/bootstrap.sh` and retry the installer. The marker acknowledges the historical failure. Docker and Compose checks still run. Terraform uses updated user data only for new hosts to avoid replacing a server containing live data.

Replace both example values before running the generator. Run it once on the server. Use a protected editor to fill GEMINI_API_KEY in secrets/hosted/.env. Keep the generated bootstrap credentials in a password manager. For private packages authenticate as root with `docker login ghcr.io -u YOUR_GITHUB_USER` using a [read-only package token](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry) at the hidden prompt. Restrict root Docker configuration access. No AWS or SSH private key is needed by GitHub Actions.

```sh
infra/hosted/deploy
systemctl enable --now insightflow.timer
systemctl list-timers insightflow.timer
journalctl -u insightflow.service -n 40
```

Expect HTTPS health UP, a usable UI and the realm discovery document. Check registration from a second network, secure login, streamed analysis, saved history, PDF export and logout. Verify client IP isolation, disk growth and host RAM under five investigations. Confirm private ports are unreachable. Establish and rehearse encrypted off-host backups before relying on the demo.

## 4. Release and recovery

The server checks stable every 15 minutes. New images are pulled by digest before activation. State files under /opt/insightflow/.release record successful and failed pairs. Changing Compose, proxy or seed configuration requires reviewing the changes, stopping the timer, rerunning the installer at the matching revision and deploying manually. Reinstalling files does not update initialized databases or realms. Rehearse any migrations independently.

If a new pair fails the health checks, the script attempts the previous healthy pair and holds the failed pair for review. On a failed first installation there is no fallback. Check the service journal and container health. Manual rollback on the server uses the following commands.

```sh
cd /opt/insightflow
systemctl stop insightflow.timer
infra/hosted/deploy rollback
```

Keep the timer stopped until stable has been corrected. To retry an explicitly reviewed release pass its full commit SHA instead of rollback. Re-enable the timer after verifying the fix. Image rollback cannot undo a database migration. Keep migrations compatible with the previous image and back up before schema changes. Monitor Docker disk usage and retain both current and previous images.

### Encrypted operator backups

Use Bash, age 1.4+, OpenSSH and Docker on the operator Mac. Keep the existing private key, and escrow it separately from the archives in a password manager. On a new installation only, create it with `mkdir -p ~/.config/insightflow && age-keygen -o ~/.config/insightflow/backup.agekey`. The SSH key must be loaded and the host verified.

Run before changes, regularly while hosted and again with writes stopped before teardown. These are operator-triggered backups. Each database has its own snapshot time. Redis sessions, quota counters, TLS state and Terraform state are excluded. Keep Terraform state separately. A fresh Redis volume signs users out and resets usage limits.

```sh
IP=$(terraform -chdir=infra/terraform output -raw public_ipv4)
snapshot=$(infra/hosted/backup "$IP") && infra/hosted/verify-backup "$snapshot"
```

Expect a successful restore of all databases, memberships, users, 25,000 orders and configuration archive verification. A wrong age identity must fail. Ignore incomplete .partial directories. Backups reside in ~/InsightFlow-backups. Treat both archives as sensitive. For recovery use a fresh isolated PostgreSQL 17 cluster with a distinct bootstrap superuser as in verify-backup. Restore the cluster before starting application services. Decrypt host.tar.age into the matching release directory as root, preserve restrictive permissions, remove the restored .release/current marker after recording its image pair, and activate that revision. Never import over a running installation. Verify authentication, history and HTTPS before switching traffic.

## 5. Teardown

Before the earlier credit or plan deadline, stop the timer and new traffic, export and verify encrypted backups outside AWS, remove the DNS record and revoke the server's registry token. From the original Terraform directory and profile review a destruction plan. Applying it permanently removes the server and its local volumes.

```sh
export AWS_PROFILE=insightflow
cd infra/terraform
terraform plan -destroy -out=destroy.tfplan
terraform show destroy.tfplan
# Only after confirming backup and destruction scope
terraform apply destroy.tfplan
terraform state list
```

Confirm an empty state, no remaining static IP, instances, snapshots or other charges in the AWS console. Disable GitHub publishing when no longer needed.

## 6. Publish a GitHub release

The [release workflow](../.github/workflows/release.yml) publishes stable versions with GitHub-generated notes. After merging to main, check the deployment and choose the exact commit you want to release. For example, to release the latest main commit as the next patch after v1.0.0, run the following only when ready to publish.

```sh
git fetch origin main --tags
git log -1 --oneline origin/main
git tag -a v1.0.1 origin/main -m "InsightFlow v1.0.1"
git push origin refs/tags/v1.0.1
```

Push one new tag at a time. Use vMAJOR.MINOR.PATCH without leading zeroes, suffixes or build metadata. The tagged commit must be reachable from main and contain the workflow. A rerun preserves an existing release. Use a new version for corrections. Check [Actions](https://github.com/meet1830/InsightFlow/actions/workflows/release.yml) and [Releases](https://github.com/meet1830/InsightFlow/releases) after pushing.

Tagging publishes release notes and source archives. Image publication and Lightsail deployment continue to follow main independently. A tag does not deploy or roll back the server.
