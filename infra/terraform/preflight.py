"""Read-only AWS checks. Print no credentials or account identifiers."""
import argparse
import json
import subprocess
from datetime import datetime, timezone
from pathlib import Path


def check(plan, bundles, blueprints):
    if (plan["accountPlanType"], plan["accountPlanStatus"]) != ("FREE", "ACTIVE"):
        raise SystemExit("Expected an active Free plan")
    credits = plan["accountPlanRemainingCredits"]
    expiry = datetime.fromisoformat(plan["accountPlanExpirationDate"].replace("Z", "+00:00"))
    days = (expiry - datetime.now(timezone.utc)).total_seconds() / 86400
    print(f"Free plan expires {expiry.isoformat()}. Remaining credits {credits['amount']} {credits['unit']}.")
    if days <= 0 or credits["amount"] <= 0:
        raise SystemExit("No free hosting period left")
    if not any(b["bundleId"] == "small_3_2" and b["isActive"] and b["ramSizeInGb"] == 2
               and b["publicIpv4AddressCount"] == 1 and b["cpuCount"] == 2
               and b["diskSizeInGb"] >= 60 and b["price"] <= 12 and "LINUX_UNIX" in b["supportedPlatforms"]
               for b in bundles):
        raise SystemExit("Check the Sydney Lightsail bundle and price before planning")
    if not any(b["blueprintId"] == "ubuntu_24_04" and b["isActive"] for b in blueprints):
        raise SystemExit("Check the Ubuntu blueprint before planning")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--profile", required=True)
    parser.add_argument("--account-id", help="Expected AWS account before SSH inputs are prepared")
    args = parser.parse_args()
    inputs = Path(__file__).with_name("terraform.tfvars.json")
    account = args.account_id
    if inputs.exists():
        configured = json.loads(inputs.read_text())["account_id"]
        if account and configured != account:
            parser.error("Expected account differs from Terraform inputs")
        account = configured
    if not account or not account.isdigit() or len(account) != 12:
        parser.error("Provide the intended 12-digit --account-id or terraform.tfvars.json")

    def aws(service, operation, region="ap-southeast-2"):
        return json.loads(subprocess.check_output([
            "aws", "--profile", args.profile, "--region", region, "--no-cli-pager",
            "--output", "json", service, operation
        ]))

    if aws("sts", "get-caller-identity")["Account"] != account:
        raise SystemExit("Profile and Terraform account do not match")
    check(aws("freetier", "get-account-plan-state", "us-east-1"),
          aws("lightsail", "get-bundles")["bundles"],
          aws("lightsail", "get-blueprints")["blueprints"])
    print("Catalog checks passed. Review credit runway, other spending and shutdown date before apply.")
