# Deploys the CDS service to Azure Container Apps, scaled to zero when idle. Run "az login" first.
# Remove everything again with: az group delete --name ckd-demo
param(
    [string]$ResourceGroup = "ckd-demo",
    [string]$Location = "swedencentral",  # student subscriptions allow only a few regions
    [string]$Image = "ghcr.io/yasssssssserrr/smart-ckd-monitor-cds:latest",
    [string]$AppLaunchUrl = "https://yasssssssserrr.github.io/smart-ckd-monitor/launch.html"
)

function Invoke-Az {
    & az @args
    if ($LASTEXITCODE -ne 0) { throw "az $($args -join ' ') failed" }
}

Invoke-Az extension add --name containerapp --upgrade
Invoke-Az provider register --namespace Microsoft.App --wait
# an existing group keeps its own region; the resources below still go to $Location
if ((Invoke-Az group exists --name $ResourceGroup) -ne "true") {
    Invoke-Az group create --name $ResourceGroup --location $Location --output none
}
# no Log Analytics workspace: log ingestion is billed separately ("az containerapp logs show" still streams)
Invoke-Az containerapp env create --name ckd-env --resource-group $ResourceGroup --location $Location --logs-destination none --output none
Invoke-Az containerapp create --name ckd-cds --resource-group $ResourceGroup --environment ckd-env `
    --image $Image --ingress external --target-port 8081 `
    --min-replicas 0 --max-replicas 1 --cpu 0.5 --memory 1.0Gi `
    --env-vars "CKD_APP_LAUNCH_URL=$AppLaunchUrl" --output none

$fqdn = Invoke-Az containerapp show --name ckd-cds --resource-group $ResourceGroup --query properties.configuration.ingress.fqdn --output tsv
Write-Host "Discovery endpoint: https://$fqdn/cds-services"
