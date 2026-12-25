import copy
import json
import sys
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
VERSION = json.loads((ROOT / ".github" / "support-matrix.json").read_text(encoding="utf-8"))["release_version"]
sys.path.insert(0, str(Path(__file__).resolve().parent))

import resolve_target
import resolve_release
import validate_support_matrix
import validate_branch_metadata


class MatrixContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.matrix = json.loads((ROOT / ".github" / "support-matrix.json").read_text(encoding="utf-8"))

    def test_inventory_has_expected_targets(self):
        self.assertEqual(self.matrix["tag_pattern"], "v<mod-version>")
        self.assertEqual(len(self.matrix["targets"]), 31)
        self.assertEqual(sum(target["loader"] == "fabric" for target in self.matrix["targets"]), 14)
        self.assertEqual(sum(target["loader"] == "forge" for target in self.matrix["targets"]), 8)
        self.assertEqual(sum(target["loader"] == "neoforge" for target in self.matrix["targets"]), 9)
        for target in self.matrix["targets"]:
            validate_support_matrix.validate_target(target, self.matrix["release_version"])

    def test_release_resolves_one_page_with_all_loader_assets(self):
        manifest = resolve_release.resolve(self.matrix, f"v{VERSION}", VERSION)
        self.assertEqual(manifest["tag"], f"v{VERSION}")
        self.assertEqual(
            [target["artifact_name"] for target in manifest["targets"]],
            [
                f"gatehousemc-fabric-mc26.3-{VERSION}.jar",
                f"gatehousemc-neoforge-mc26.3-{VERSION}.jar",
                f"gatehousemc-fabric-mc26.1.2-{VERSION}.jar",
                f"gatehousemc-neoforge-mc26.1.2-{VERSION}.jar",
                f"gatehousemc-fabric-mc1.21.1-{VERSION}.jar",
                f"gatehousemc-neoforge-mc1.21.1-{VERSION}.jar",
                f"gatehousemc-fabric-mc1.20.1-{VERSION}.jar",
                f"gatehousemc-forge-mc1.20.1-{VERSION}.jar",
            ],
        )

    def test_release_workflow_smokes_every_java_version_it_releases(self):
        workflow = (ROOT / ".github" / "workflows" / "release.yml").read_text(encoding="utf-8")
        for target in resolve_release.resolve(self.matrix, f"v{VERSION}", VERSION)["targets"]:
            self.assertIn(f'select(.java == "{target["java"]}")', workflow, target["id"])

    def test_release_rejects_a_ready_target_nothing_would_publish(self):
        matrix = copy.deepcopy(self.matrix)
        extra = copy.deepcopy(next(t for t in matrix["targets"] if t["id"] == "fabric-1.21.1"))
        extra["id"] = "fabric-1.20.4"
        matrix["targets"].append(extra)
        with self.assertRaises(ValueError):
            resolve_release.resolve(matrix, f"v{VERSION}", VERSION)

    def test_release_workflow_publishes_every_target_to_curseforge(self):
        workflow = (ROOT / ".github" / "workflows" / "release.yml").read_text(encoding="utf-8")
        curseforge = [step for step in workflow.split("      - name: ") if "curseforge-id:" in step]
        self.assertEqual(len(curseforge), len(resolve_release.RELEASE_TARGETS))
        for target_id in resolve_release.RELEASE_TARGETS:
            key = target_id.replace("-", "_").replace(".", "_")
            matching = [step for step in curseforge if f"outputs.{key}_artifact_name" in step]
            self.assertEqual(len(matching), 1, target_id)
            self.assertIn(f"loaders: {target_id.split('-')[0]}\n", matching[0])
            self.assertIn(f"game-versions: ${{{{ steps.target.outputs.{key}_minecraft }}}}", matching[0])

    def test_gradle_properties_match_every_released_target(self):
        props = validate_branch_metadata.parse_properties(
            (ROOT / "gradle.properties").read_text(encoding="utf-8")
        )
        for target_id in resolve_release.RELEASE_TARGETS:
            target = next(t for t in self.matrix["targets"] if t["id"] == target_id)
            validate_branch_metadata.validate(target, props)

    def test_release_rejects_loader_qualified_tag(self):
        with self.assertRaises(ValueError):
            resolve_release.resolve(self.matrix, f"v{VERSION}-fabric-mc1.21.1", VERSION)

    def test_resolver_requires_ready_target(self):
        target = resolve_target.resolve_matrix(self.matrix, VERSION, "fabric", "1.21.1", True)
        self.assertEqual(target["id"], "fabric-1.21.1")
        with self.assertRaises(SystemExit):
            resolve_target.resolve_matrix(self.matrix, VERSION, "fabric", "1.14.4", True)

    def test_resolver_rejects_wrong_version(self):
        with self.assertRaises(SystemExit):
            resolve_target.resolve_matrix(self.matrix, "1.0.1", "fabric", "1.21.1", False)

    def test_branch_metadata_matches_current_target(self):
        target = resolve_target.resolve_matrix(self.matrix, VERSION, "fabric", "1.21.1", True)
        props = validate_branch_metadata.parse_properties(
            (ROOT / "gradle.properties").read_text(encoding="utf-8")
        )
        self.assertEqual(props["mod_version"], target["mod_version"])

    def test_publish_gate_cannot_bypass_required_gates(self):
        target = copy.deepcopy(next(t for t in self.matrix["targets"] if t["id"] == "fabric-1.21.1"))
        target["gates"]["publishable"] = True
        target["gates"]["server_e2e"] = False
        with self.assertRaises(SystemExit):
            validate_support_matrix.validate_target(target, self.matrix["release_version"])

    def test_ready_target_cannot_use_dynamic_dependency_pin(self):
        target = copy.deepcopy(next(t for t in self.matrix["targets"] if t["id"] == "fabric-1.21.1"))
        target["dependencies"]["loom"] = "1.17-SNAPSHOT"
        with self.assertRaises(SystemExit):
            validate_support_matrix.validate_target(target, self.matrix["release_version"])


if __name__ == "__main__":
    unittest.main()
