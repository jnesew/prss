import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from urllib.error import HTTPError

spec = importlib.util.spec_from_file_location("audit", Path(__file__).with_name("audit-dependencies.py"))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)


class Response(io.BytesIO):
    def __init__(self, data, headers=None):
        super().__init__(json.dumps(data).encode())
        self.headers = headers or {}


class DependencyAuditTest(unittest.TestCase):
    def test_pagination_includes_later_advisories_and_deduplicates(self):
        first = {"ghsa_id": "GHSA-first", "withdrawn_at": None}
        second = {"ghsa_id": "GHSA-second", "withdrawn_at": None}
        with patch.object(audit, "build_opener") as opener:
            opener.return_value.open.side_effect = [
                Response([first], {"Link": '<https://api.github.com/advisories?after=cursor>; rel="next"'}),
                Response([first, second]),
            ]
            self.assertEqual(audit.fetch_advisories(["example:library@1.0"]), [first, second])

    def test_foreign_pagination_is_rejected_before_second_request(self):
        with patch.object(audit, "build_opener") as opener:
            opener.return_value.open.return_value = Response([], {"Link": '<https://example.com/>; rel="next"'})
            with self.assertRaises(ValueError):
                audit.fetch_advisories(["example:library@1.0"])
            self.assertEqual(opener.return_value.open.call_count, 1)

    def test_redirects_are_rejected(self):
        with self.assertRaises(ValueError):
            audit.NoRedirects().redirect_request(None, None, 302, "redirect", {}, "https://example.com")

    def test_api_failure_invalidates_previous_clean_report(self):
        with tempfile.TemporaryDirectory() as directory:
            inventory = Path(directory) / "inventory.json"
            output = Path(directory) / "report.json"
            inventory.write_text(json.dumps({"gradleVersion": "9.9.1", "gradleHome": directory,
                                            "components": [{"group": "example", "name": "library", "version": "1.0"}]}))
            output.write_text('{"status":"no-known-advisories"}')
            error = HTTPError(audit.API, 403, "rate limit", {}, None)
            self.addCleanup(error.close)
            with patch.object(audit, "bundled_components", return_value=([], [])), \
                 patch.object(audit, "fetch_advisories", side_effect=error):
                with self.assertRaises(HTTPError):
                    audit.audit(inventory, output)
            self.assertEqual(json.loads(output.read_text())["status"], "incomplete")

    def test_empty_inventory_is_not_clean(self):
        with tempfile.TemporaryDirectory() as directory:
            inventory = Path(directory) / "inventory.json"
            output = Path(directory) / "report.json"
            inventory.write_text('{"components":[]}')
            with self.assertRaises(ValueError):
                audit.audit(inventory, output)
            self.assertEqual(json.loads(output.read_text())["status"], "incomplete")

    def test_malformed_api_response_is_not_clean(self):
        with patch.object(audit, "build_opener") as opener:
            opener.return_value.open.return_value = Response({"message": "rate limited"})
            with self.assertRaises(ValueError):
                audit.fetch_advisories(["example:library@1.0"])

    def test_unmapped_libraries_prevent_a_clean_result(self):
        with tempfile.TemporaryDirectory() as directory:
            inventory = Path(directory) / "inventory.json"
            output = Path(directory) / "report.json"
            inventory.write_text(json.dumps({"gradleVersion": "9.9.1", "gradleHome": directory,
                                            "components": [{"group": "example", "name": "library", "version": "1.0"}]}))
            with patch.object(audit, "bundled_components", return_value=([], ["unknown.jar"])), \
                 patch.object(audit, "fetch_advisories", return_value=[]), patch("builtins.print"):
                self.assertEqual(audit.audit(inventory, output), 2)
            self.assertEqual(json.loads(output.read_text())["status"], "incomplete")

    def test_advisory_without_cve_still_fails_the_audit(self):
        with tempfile.TemporaryDirectory() as directory:
            inventory = Path(directory) / "inventory.json"
            output = Path(directory) / "report.json"
            inventory.write_text(json.dumps({"gradleVersion": "9.9.1", "gradleHome": directory,
                                            "components": [{"group": "example", "name": "library", "version": "1.0"}]}))
            advisory = {"ghsa_id": "GHSA-test", "cve_id": None, "summary": "Known vulnerability",
                        "severity": "high", "html_url": "https://github.com/advisories/GHSA-test"}
            with patch.object(audit, "bundled_components", return_value=([], [])), \
                 patch.object(audit, "fetch_advisories", return_value=[advisory]), patch("builtins.print"):
                self.assertEqual(audit.audit(inventory, output), 1)
            self.assertEqual(json.loads(output.read_text())["status"], "findings")


if __name__ == "__main__":
    unittest.main()
