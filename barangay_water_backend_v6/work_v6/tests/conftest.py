import os

# Keep unit/integration tests isolated from a developer's configured database.
os.environ["DATABASE_URL"] = "sqlite:////tmp/barangay_water_backend_test_settings.db"
