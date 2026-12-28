import unittest
from contextlib import redirect_stdout
from datetime import datetime, timedelta, timezone
from io import StringIO

from preflight import check


class PreflightTest(unittest.TestCase):
    def test_expected_free_plan_and_catalog_only(self):
        plan = dict(accountPlanType="FREE", accountPlanStatus="ACTIVE",
                    accountPlanRemainingCredits=dict(amount=100, unit="USD"),
                    accountPlanExpirationDate=(datetime.now(timezone.utc)+timedelta(days=90)).isoformat())
        bundle = dict(bundleId="small_3_2", ramSizeInGb=2, price=12,
                      publicIpv4AddressCount=1, cpuCount=2, diskSizeInGb=60,
                      isActive=True, supportedPlatforms=["LINUX_UNIX"])
        os_image = dict(blueprintId="ubuntu_24_04", isActive=True)
        with redirect_stdout(StringIO()):
            check(plan, [bundle], [os_image])
            for changed, server, image in [
                (dict(plan, accountPlanType="PAID"), bundle, os_image),
                (dict(plan, accountPlanExpirationDate="2000-01-01T00:00:00Z"), bundle, os_image),
                (plan, dict(bundle, price=24), os_image),
                (plan, dict(bundle, publicIpv4AddressCount=0), os_image),
                (plan, bundle, dict(os_image, isActive=False)),
            ]:
                with self.assertRaises(SystemExit):
                    check(changed, [server], [image])


if __name__ == "__main__":
    unittest.main()
