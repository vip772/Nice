"""Source-level checks for license expiry and child-process configuration recovery."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
child = (root / "runtime/src/main/java/com/nice/mm/runtime/HostChildRuntime.java").read_text()
host = (root / "runtime/src/main/java/com/nice/mm/runtime/HostRuntime.java").read_text()
model = (root / "app/src/main/java/com/nice/mm/SettingsModel.kt").read_text()
app = (root / "app/src/main/java/com/nice/mm/ui/NiceApp.kt").read_text()

client = (root / "runtime/src/main/java/com/nice/mm/runtime/license/OfflineLicenseClient.java").read_text()
activity = (root / "app/src/main/java/com/nice/mm/MainActivity.kt").read_text()
provider = (root / "runtime/src/main/java/com/nice/mm/runtime/config/ConfigProvider.java").read_text()
protocol = (root / "runtime/src/main/java/com/nice/mm/runtime/license/OfflineLicenseProtocol.java").read_text()

assert child.index("registerContentObserver(") < child.index("OfflineLicenseClient.read(application)")
assert "configuration.latch(ConfigStore.SCHEMA.defaults())" not in child, \
    "Child authorization failure must not permanently latch defaults"
assert child.count("configuration.latch(values)") == 1
assert child.index("if (!license.authorized())") < child.index("configuration.latch(values)")
assert child.index("if (!licenseActive())") < child.index("features.apply(values, services.hostEnvironment());")
assert child.index("features.apply(values, services.hostEnvironment());") < child.index("if (!licenseActive())", child.index("features.apply(values, services.hostEnvironment());"))
assert "features.setAuthorization(this::licenseActive);" in child

assert host.index("OfflineLicenseClient.read(context)") < host.index("if (!licenseActive())")
assert host.index("if (!licenseActive())") < host.index("features.apply(configuration, environment);")
assert "features.setAuthorization(this::licenseActive);" in host

for source in (host, child):
    assert "expiry.expired()" in source and "expiry.rearmAfterResume()" in source
    assert "expiry.close();" in source and "expiry.clear();" in source
    assert source.index("expiry.arm(license.deadlineElapsedMillis())") < source.index("features.apply(")
assert provider.index("getPackagesForUid") < provider.index("OfflineLicenseProtocol.call")
assert protocol.index("if (install && !self)") < protocol.index("store.save(") < protocol.index("notifyChange(")
assert protocol.index("if (self)") < protocol.index('reply.putString("deviceId"')
private_reply = protocol[protocol.index("if (self) {"):].split("}", 1)[0]
assert 'reply.putLong("activatedAt", store.activatedAtMillis(snapshot))' in private_reply
assert protocol.count('"activatedAt"') == 1, "Activation metadata must stay local to Nice"
assert 'reply.getLong("activatedAt", 0L)' in client, "Older replies have no activation timestamp"
assert client.count("long started = SystemClock.elapsedRealtime();") == 2
assert "elapsedDeadline(authorized, expires, verified, started)" in client
assert "model.refreshLicense()" in activity[activity.index("override fun onResume()"):]
assert "licenseDeadlineElapsed = result?.deadlineElapsedMillis" in model
expiry = model[model.index("private fun scheduleLicenseExpiry()"):model.index("/** Authorization I/O")]
assert "licenseAuthorized = false" in expiry and "licenseDeadlineElapsed = 0L" in expiry
assert expiry.index("licenseAuthorized = false") < expiry.index("refreshLicense()")
assert "licenseDeadlineElapsed != deadline" in expiry
assert "licenseExpiryRefresh = if (licenseAuthorized)" not in model
assert expiry.index("main::removeCallbacks") < expiry.index("if (!licenseAuthorized) return") < (
    expiry.index("if (deadline == OfflineLicenseDeadline.PERMANENT_DEADLINE) return")
) < expiry.index("OfflineLicenseDeadline.remaining(") < expiry.index("main.postDelayed(")
settings = (root / "app/src/main/java/com/nice/mm/ui/SettingsPage.kt").read_text()
assert "if (model.licenseIsActive) LicenseStatusCard(" in settings
assert 'if (expiresAt == OfflineLicenseVerifier.PERMANENT_EXPIRY) "永久有效"' in settings
assert '有效期至：${timestamp(expiresAt)}' in settings
assert "val licenseRequired = !model.licenseChecked || !model.licenseIsActive" in app
assert "LicenseRequiredPage(model" in app

# The copy action is the only way to retrieve the device ID on the license page.
ui = root / "app/src/main/java/com/nice/mm/ui"
page = (ui / "LicenseRequiredPage.kt").read_text()
header = (ui / "LicenseHeader.kt").read_text()
controls = (ui / "LicenseControls.kt").read_text()
assert "deviceid" not in (header + controls).lower(), "Keep the ID out of the header and device labels"
assert not any(text in page for text in ("SelectionContainer", "Text(deviceId", "长按机器码", "机器码尾号"))
assert 'ClipData.newPlainText("Nice 机器码", deviceId)' in page and "ClipDescription.EXTRA_IS_SENSITIVE" in page
assert "PasswordVisualTransformation()" in page and "model.activateLicense(code)" in page, \
    "The license contains the device ID: hide the input without altering the submitted code"

print("PASS offline-license source gates: child latch/recovery, runtime authorization, UI monotonic expiry, device ID privacy")
