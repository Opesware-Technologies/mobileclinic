# No defaults for project/region: they are chosen by the owner. Cloud SQL and Cloud Run share var.region.
variable "project_id" { type = string }
variable "region" { type = string }
variable "environment" {
  type        = string
  description = "staging or production"
}
variable "github_repository" {
  type        = string
  description = "owner/repo allowed to deploy via Workload Identity Federation"
}
variable "api_image" {
  type        = string
  description = "Jib-built image in Artifact Registry"
}
variable "keycloak_image" { type = string }
variable "alert_email" { type = string }
variable "db_tier" {
  type    = string
  default = "db-custom-2-7680"
}
