locals {
  name = "opes-${var.environment}"
}

resource "google_project_service" "apis" {
  for_each = toset([
    "run.googleapis.com", "sqladmin.googleapis.com", "secretmanager.googleapis.com",
    "artifactregistry.googleapis.com", "storage.googleapis.com", "monitoring.googleapis.com",
    "iamcredentials.googleapis.com", "sts.googleapis.com", "pubsub.googleapis.com",
  ])
  service            = each.key
  disable_on_destroy = false
}

resource "google_artifact_registry_repository" "images" {
  repository_id = "${local.name}-images"
  format        = "DOCKER"
  location      = var.region
  depends_on    = [google_project_service.apis]
}

# ---- Service accounts (least privilege) ----
resource "google_service_account" "api" {
  account_id = "${local.name}-api"
}
resource "google_service_account" "keycloak" {
  account_id = "${local.name}-keycloak"
}
resource "google_service_account" "deployer" {
  account_id = "${local.name}-deployer"
}

resource "google_project_iam_member" "api_sql" {
  project = var.project_id
  role    = "roles/cloudsql.client"
  member  = "serviceAccount:${google_service_account.api.email}"
}
resource "google_project_iam_member" "keycloak_sql" {
  project = var.project_id
  role    = "roles/cloudsql.client"
  member  = "serviceAccount:${google_service_account.keycloak.email}"
}
resource "google_project_iam_member" "api_pubsub" {
  project = var.project_id
  role    = "roles/pubsub.publisher"
  member  = "serviceAccount:${google_service_account.api.email}"
}
resource "google_project_iam_member" "deployer_run" {
  project = var.project_id
  role    = "roles/run.developer"
  member  = "serviceAccount:${google_service_account.deployer.email}"
}
resource "google_artifact_registry_repository_iam_member" "deployer_push" {
  repository = google_artifact_registry_repository.images.name
  location   = var.region
  role       = "roles/artifactregistry.writer"
  member     = "serviceAccount:${google_service_account.deployer.email}"
}
resource "google_service_account_iam_member" "deployer_act_as_api" {
  service_account_id = google_service_account.api.name
  role               = "roles/iam.serviceAccountUser"
  member             = "serviceAccount:${google_service_account.deployer.email}"
}

# ---- Workload Identity Federation (no key files) ----
resource "google_iam_workload_identity_pool" "github" {
  workload_identity_pool_id = "${local.name}-github"
}
resource "google_iam_workload_identity_pool_provider" "github" {
  workload_identity_pool_id          = google_iam_workload_identity_pool.github.workload_identity_pool_id
  workload_identity_pool_provider_id = "github"
  attribute_mapping = {
    "google.subject"       = "assertion.sub"
    "attribute.repository" = "assertion.repository"
  }
  attribute_condition = "assertion.repository == \"${var.github_repository}\""
  oidc {
    issuer_uri = "https://token.actions.githubusercontent.com"
  }
}
resource "google_service_account_iam_member" "wif_deployer" {
  service_account_id = google_service_account.deployer.name
  role               = "roles/iam.workloadIdentityUser"
  member             = "principalSet://iam.googleapis.com/${google_iam_workload_identity_pool.github.name}/attribute.repository/${var.github_repository}"
}

# ---- Cloud SQL (regional HA + PITR) ----
resource "google_sql_database_instance" "pg" {
  name                = "${local.name}-pg"
  database_version    = "POSTGRES_16"
  region              = var.region
  deletion_protection = true
  settings {
    tier              = var.db_tier
    availability_type = "REGIONAL"
    backup_configuration {
      enabled                        = true
      point_in_time_recovery_enabled = true
      start_time                     = "02:00"
      transaction_log_retention_days = 7
    }
    ip_configuration {
      ipv4_enabled = false
      ssl_mode     = "ENCRYPTED_ONLY"
    }
    database_flags {
      name  = "log_checkpoints"
      value = "on"
    }
  }
  depends_on = [google_project_service.apis]
}
resource "google_sql_database" "opes" {
  name     = "opes"
  instance = google_sql_database_instance.pg.name
}
resource "google_sql_database" "keycloak" {
  name     = "keycloak_db"
  instance = google_sql_database_instance.pg.name
}

# ---- Secret Manager (values are set out-of-band, never in Terraform) ----
resource "google_secret_manager_secret" "secrets" {
  for_each  = toset([
    "db-app-password", "db-keycloak-password", "step-up-secret", "keycloak-admin-password",
    # added by the deployment pack (docs/INFRA_REVIEW.md): names only, values are set out-of-band
    "hmac-master-secret", "webhooks-secret-key", "identity-exchange-secret", "db-migration-password",
  ])
  secret_id = "${local.name}-${each.key}"
  replication {
    auto {}
  }
}
resource "google_secret_manager_secret_iam_member" "api_access" {
  for_each  = toset(["db-app-password", "step-up-secret", "hmac-master-secret", "webhooks-secret-key", "identity-exchange-secret"])
  secret_id = google_secret_manager_secret.secrets[each.key].id
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${google_service_account.api.email}"
}
resource "google_secret_manager_secret_iam_member" "kc_access" {
  for_each  = toset(["db-keycloak-password", "keycloak-admin-password"])
  secret_id = google_secret_manager_secret.secrets[each.key].id
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${google_service_account.keycloak.email}"
}

# ---- Cloud Storage (tenant-keyed objects, no public access) ----
resource "google_storage_bucket" "exports" {
  name                        = "${var.project_id}-${local.name}-exports"
  location                    = var.region
  uniform_bucket_level_access = true
  public_access_prevention    = "enforced"
  versioning { enabled = true }
}
resource "google_storage_bucket_iam_member" "api_objects" {
  bucket = google_storage_bucket.exports.name
  role   = "roles/storage.objectUser"
  member = "serviceAccount:${google_service_account.api.email}"
}

# ---- Pub/Sub ----
resource "google_pubsub_topic" "events" {
  name = "${local.name}-domain-events"
}
resource "google_pubsub_topic" "events_dlq" {
  name = "${local.name}-domain-events-dlq"
}

# ---- Cloud Run: API ----
resource "google_cloud_run_v2_service" "api" {
  name     = "${local.name}-api"
  location = var.region
  template {
    service_account = google_service_account.api.email
    scaling {
      min_instance_count = 1
    }
    containers {
      image = var.api_image
      env {
        name  = "OPES_SECURITY_MODE"
        value = "keycloak"
      }
      env {
        name  = "OPES_SECURITY_ENVIRONMENT"
        value = var.environment
      }
      env {
        name = "OPES_SECURITY_STEP_UP_SECRET"
        value_source {
          secret_key_ref {
            secret  = google_secret_manager_secret.secrets["step-up-secret"].secret_id
            version = "latest"
          }
        }
      }
    }
    volumes {
      name = "cloudsql"
      cloud_sql_instance {
        instances = [google_sql_database_instance.pg.connection_name]
      }
    }
  }
}

# ---- Cloud Run: Keycloak (HA, jdbc-ping; realm imported from config/keycloak) ----
resource "google_cloud_run_v2_service" "keycloak" {
  name     = "${local.name}-keycloak"
  location = var.region
  template {
    service_account = google_service_account.keycloak.email
    scaling {
      min_instance_count = 2
    }
    containers {
      image = var.keycloak_image
      args  = ["start", "--optimized", "--import-realm"]
      env {
        name  = "KC_DB"
        value = "postgres"
      }
      env {
        name  = "KC_CACHE_STACK"
        value = "jdbc-ping"
      }
      env {
        name = "KC_DB_PASSWORD"
        value_source {
          secret_key_ref {
            secret  = google_secret_manager_secret.secrets["db-keycloak-password"].secret_id
            version = "latest"
          }
        }
      }
    }
    volumes {
      name = "cloudsql"
      cloud_sql_instance {
        instances = [google_sql_database_instance.pg.connection_name]
      }
    }
  }
}

# ---- Monitoring alerts ----
resource "google_monitoring_notification_channel" "email" {
  display_name = "${local.name}-oncall"
  type         = "email"
  labels       = { email_address = var.alert_email }
}
resource "google_monitoring_alert_policy" "api_5xx" {
  display_name = "${local.name} API 5xx rate"
  combiner     = "OR"
  conditions {
    display_name = "5xx responses"
    condition_threshold {
      filter          = "resource.type=\"cloud_run_revision\" AND metric.type=\"run.googleapis.com/request_count\" AND metric.labels.response_code_class=\"5xx\" AND resource.labels.service_name=\"${local.name}-api\""
      comparison      = "COMPARISON_GT"
      threshold_value = 5
      duration        = "300s"
      aggregations {
        alignment_period   = "60s"
        per_series_aligner = "ALIGN_RATE"
      }
    }
  }
  notification_channels = [google_monitoring_notification_channel.email.id]
}
resource "google_monitoring_alert_policy" "sql_cpu" {
  display_name = "${local.name} Cloud SQL CPU"
  combiner     = "OR"
  conditions {
    display_name = "CPU > 80%"
    condition_threshold {
      filter          = "resource.type=\"cloudsql_database\" AND metric.type=\"cloudsql.googleapis.com/database/cpu/utilization\""
      comparison      = "COMPARISON_GT"
      threshold_value = 0.8
      duration        = "600s"
    }
  }
  notification_channels = [google_monitoring_notification_channel.email.id]
}
