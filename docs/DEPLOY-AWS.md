# Deploy the CDS service to AWS Lambda

A second demo deployment next to Azure. The Lambda function runs the same Spring Boot jar in a container image, with the [AWS Lambda Web Adapter](https://github.com/awslabs/aws-lambda-web-adapter) in front of port 8081. It is a demo for synthetic data: the function URL is public and JWT verification stays off.

Region: `eu-north-1` (use the region your AWS project is set up in). Replace `<account-id>` with your 12-digit account ID.

## Cost and limits

- Idle cost is close to zero: Lambda and function URLs are in the free tier for this traffic, and the image in ECR is about 0.3 GB.
- Set a budget alert first (Billing → Budgets, for example 5 USD with an email alert).
- The first call after an idle period starts the JVM and takes about 10 seconds; later calls took about 40 ms in a test.
- A reserved-concurrency cap was refused on a new account, because AWS keeps 10 executions unreserved. Anyone with the URL can call the function, so the budget alert is the only guard.

## Steps

1. Sign in with the AWS CLI: `aws login --region eu-north-1`.
2. Create the repository: `aws ecr create-repository --repository-name ckd-cds --region eu-north-1 --image-scanning-configuration scanOnPush=true`.
3. Build from the repository root. `--provenance=false` matters: Lambda does not accept an image index.

   ```bash
   docker build --platform linux/amd64 --provenance=false -f cds-service/Dockerfile.lambda -t <account-id>.dkr.ecr.eu-north-1.amazonaws.com/ckd-cds:lambda-1 .
   ```

4. Log in to ECR and push. On Windows, Docker's credential store cannot hold the long ECR token ("stub received bad data"). Use a temporary `DOCKER_CONFIG` folder whose `config.json` holds the login under `auths`, then delete the folder.

   ```bash
   aws ecr get-login-password --region eu-north-1 | docker login --username AWS --password-stdin <account-id>.dkr.ecr.eu-north-1.amazonaws.com
   docker push <account-id>.dkr.ecr.eu-north-1.amazonaws.com/ckd-cds:lambda-1
   ```

5. Create a role with a Lambda trust policy and the managed policy `AWSLambdaBasicExecutionRole` (logging only).
6. Create the function from the image: 1024 MB, 30 s timeout, x86_64, and the environment variable `CKD_APP_LAUNCH_URL=https://yasssssssserrr.github.io/smart-ckd-monitor/launch.html`.
7. Create a function URL with auth type `NONE`, and add two permissions for principal `*`: `lambda:InvokeFunctionUrl` (with `--function-url-auth-type NONE`) and `lambda:InvokeFunction` (with `--invoked-via-function-url`).
8. Check it: `curl https://<function-url>/cds-services` returns the `ckd-egfr` service. Then add that URL in the [CDS Hooks sandbox](https://sandbox.cds-hooks.org).

## What the image sets

`cds-service/Dockerfile.lambda` copies the adapter into `/opt/extensions`, sets `AWS_LWA_PORT=8081`, uses `/cds-services` as the readiness check, and starts the JVM with a serial garbage collector and tiered compilation stopped at level 1 to shorten the start.

## Remove it

```bash
aws lambda delete-function-url-config --function-name ckd-cds --region eu-north-1
aws lambda delete-function --function-name ckd-cds --region eu-north-1
aws ecr delete-repository --repository-name ckd-cds --region eu-north-1 --force
aws iam detach-role-policy --role-name ckd-cds-lambda --policy-arn arn:aws:iam::aws:policy/service-role/AWSLambdaBasicExecutionRole
aws iam delete-role --role-name ckd-cds-lambda
```

## Deploy from GitHub Actions (OIDC)

The workflow [deploy-aws.yml](../.github/workflows/deploy-aws.yml) rebuilds the image, pushes it to ECR tagged with the commit and updates the function. It runs by hand from the Actions tab and signs in with GitHub OIDC, so no AWS keys are stored.

One-time setup in AWS:

1. Create the OIDC provider `https://token.actions.githubusercontent.com` with the audience `sts.amazonaws.com`.
2. Create a role whose trust policy allows `sts:AssumeRoleWithWebIdentity` from that provider only when `aud` is `sts.amazonaws.com` and `sub` is `repo:yasssssssserrr@66909542/smart-ckd-monitor@1484027866:ref:refs/heads/main`. Other branches, forks and pull requests cannot assume it. This repository issues tokens with the immutable subject, which carries the numeric owner and repository IDs; check yours with `gh api repos/<owner>/<repo>/actions/oidc/customization/sub`, or the role cannot be assumed.
3. Give the role only what the workflow does: `ecr:GetAuthorizationToken`; the ECR push actions on the `ckd-cds` repository; `lambda:UpdateFunctionCode`, `lambda:GetFunction` and `lambda:GetFunctionConfiguration` on the `ckd-cds` function.
4. Set two repository variables (Settings → Secrets and variables → Actions → Variables): `AWS_ROLE_ARN` (the role) and `AWS_CDS_URL` (the function's discovery URL, used by the smoke test).

The smoke test fails the run if `/cds-services` does not list `ckd-egfr`.

## Not covered

- A full CDS Hooks card round trip from the sandbox; only the discovery call is tested.
- Automatic deploys on push. The workflow is manual on purpose, so a commit cannot change the public demo by itself.
