import hashlib
import io
import unittest
import zipfile

import validate_artifact


def make_jar(entries):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as archive:
        for name, content in entries.items():
            archive.writestr(name, content)
    return buffer.getvalue()


def make_artifact(extra=None, index=None):
    library = make_jar({"org/sqlite/JDBC.class": b"class"})
    if index is None:
        index = f"{hashlib.sha256(library).hexdigest()} sqlite-jdbc.jar\n"
    entries = {
        "META-INF/neoforge.mods.toml": (
            'modId="gatehousemc"\n'
            'version="1.1.0"\n'
            'versionRange="[1.21.1,1.21.2)"\n'
        ),
        "com/gatehousemc/platform/neoforge/GatehouseNeoForgeMod.class": b"class",
        "META-INF/libraries/sqlite-jdbc.jar": library,
        "META-INF/libraries/index.txt": index,
    }
    entries.update(extra or {})
    return zipfile.ZipFile(io.BytesIO(make_jar(entries)))


class ArtifactValidatorTest(unittest.TestCase):
    def assert_rejected(self, **artifact):
        with make_artifact(**artifact) as archive, self.assertRaises(SystemExit):
            validate_artifact.validate_private_libraries(archive)

    def test_accepts_private_libraries(self):
        with make_artifact() as archive:
            validate_artifact.validate_neoforge(archive, "1.1.0", "1.21.1")
            validate_artifact.validate_private_libraries(archive)
            self.assertTrue(validate_artifact.contains_path(archive, "org/sqlite/JDBC.class"))

    def test_accepts_the_shared_permissions_api(self):
        with make_artifact(extra={"META-INF/jars/fabric-permissions-api-0.3.1.jar": b"mod"}) as archive:
            validate_artifact.validate_private_libraries(archive)

    def test_rejects_jar_in_jar_libraries(self):
        for folder in ("META-INF/jarjar/", "META-INF/jars/"):
            with self.subTest(folder=folder):
                self.assert_rejected(extra={f"{folder}okhttp.jar": b"jar"})

    def test_rejects_library_classes_in_the_outer_jar(self):
        self.assert_rejected(extra={"org/sqlite/JDBC.class": b"class"})

    def test_rejects_unindexed_library(self):
        self.assert_rejected(extra={"META-INF/libraries/extra.jar": b"jar"})

    def test_rejects_wrong_checksum(self):
        self.assert_rejected(index="00 sqlite-jdbc.jar\n")


if __name__ == "__main__":
    unittest.main()
