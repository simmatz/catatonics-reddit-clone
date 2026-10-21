#!/usr/bin/env bash
set -euo pipefail

sudo apt-get update -qq
sudo apt-get install -y -qq curl rsync

command -v docker >/dev/null 2>&1 || curl -fsSL https://get.docker.com | sudo sh

sudo systemctl enable --now docker
sudo usermod -aG docker "$USER"

if ! grep -q '^/swapfile ' /proc/swaps; then
  sudo fallocate -l 1G /swapfile
  sudo chmod 600 /swapfile
  sudo mkswap /swapfile
  sudo swapon /swapfile
  grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab >/dev/null
fi

sudo apt-get install -y gpg
sudo mkdir -p /etc/apt/keyrings
sudo wget -O /etc/apt/keyrings/grafana.asc https://apt.grafana.com/gpg-full.key
sudo chmod 644 /etc/apt/keyrings/grafana.asc
echo "deb [signed-by=/etc/apt/keyrings/grafana.asc] https://apt.grafana.com stable main" \
  | sudo tee /etc/apt/sources.list.d/grafana.list

sudo apt-get update
sudo apt-get install -y alloy

sudo tee /etc/alloy/config.alloy > /dev/null << 'EOF'
// 1. Your backend's metrics: the /metrics endpoint
prometheus.scrape "backend" {
  targets = [{
    "__address__" = "localhost:9464",
    "job"         = "backend",
    "instance"    = constants.hostname,
  }]
  metrics_path    = "/metrics"
  scrape_interval = "60s"
  forward_to      = [prometheus.remote_write.course.receiver]
}

// 2. Push the metrics to the course monitoring system
prometheus.remote_write "course" {
  external_labels = {
    team = "catatonics",
  }
  endpoint {
    url = "https://metrics.kubernetes.devops.cs.ut.ee/catatonics/prometheus/api/v1/write"
  }
}
EOF

alloy fmt /etc/alloy/config.alloy > /dev/null && echo "Alloy config OK"
sudo systemctl enable --now alloy
sudo systemctl reload alloy
