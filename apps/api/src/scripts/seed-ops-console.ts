import 'dotenv/config';
import { PrismaClient } from '@prisma/client';

const prisma = new PrismaClient();

export async function seedOpsConsoleSampleData(prismaClient: PrismaClient) {
  const localTarget = await prismaClient.deploymentTarget.upsert({
    where: {
      name_environment: {
        name: 'local-stack',
        environment: 'LOCAL'
      }
    },
    update: {
      baseUrl: 'http://localhost:3000',
      deployType: 'DOCKER_COMPOSE',
      isActive: true
    },
    create: {
      name: 'local-stack',
      environment: 'LOCAL',
      baseUrl: 'http://localhost:3000',
      deployType: 'DOCKER_COMPOSE',
      isActive: true
    }
  });

  const release = await prismaClient.releaseVersion.upsert({
    where: {
      versionCode: 'v0.1.0-local'
    },
    update: {
      gitCommitSha: 'local-dev-bootstrap',
      title: 'Local bootstrap release',
      releaseNote: 'Initial local infrastructure, Prisma schema, API skeleton, and ops console placeholders.'
    },
    create: {
      versionCode: 'v0.1.0-local',
      gitCommitSha: 'local-dev-bootstrap',
      title: 'Local bootstrap release',
      releaseNote: 'Initial local infrastructure, Prisma schema, API skeleton, and ops console placeholders.'
    }
  });

  const existingPipeline = await prismaClient.pipelineRun.findFirst({
    where: {
      pipelineName: 'local-bootstrap',
      gitCommitSha: 'local-dev-bootstrap'
    }
  });

  const pipelineRun =
    existingPipeline ||
    (await prismaClient.pipelineRun.create({
      data: {
        pipelineName: 'local-bootstrap',
        triggerType: 'MANUAL',
        gitBranch: 'local',
        gitCommitSha: 'local-dev-bootstrap',
        gitCommitMessage: 'Bootstrap local full-stack environment',
        status: 'SUCCEEDED',
        startedAt: new Date(Date.now() - 90_000),
        finishedAt: new Date(Date.now() - 20_000),
        durationMs: 70_000,
        buildLogUrl: 'local://bootstrap/logs',
        rawPayloadJson: {
          source: 'seed-script',
          description: 'Synthetic local bootstrap pipeline run'
        }
      }
    }));

  const existingDeployment = await prismaClient.deploymentRecord.findFirst({
    where: {
      releaseVersionId: release.id,
      pipelineRunId: pipelineRun.id,
      deploymentTargetId: localTarget.id
    }
  });

  if (!existingDeployment) {
    await prismaClient.deploymentRecord.create({
      data: {
        releaseVersionId: release.id,
        pipelineRunId: pipelineRun.id,
        deploymentTargetId: localTarget.id,
        status: 'SUCCEEDED',
        startedAt: new Date(Date.now() - 60_000),
        finishedAt: new Date(Date.now() - 15_000),
        durationMs: 45_000,
        detailJson: {
          deployedBy: 'seed-script',
          services: ['postgres', 'redis', 'minio', 'api'],
          notes: 'Initial local deployment record for ops console development'
        }
      }
    });
  }

}

async function main() {
  await seedOpsConsoleSampleData(prisma);
  console.log('Seeded ops console sample data.');
}

main()
  .catch((error) => {
    console.error(error);
    process.exit(1);
  })
  .finally(async () => {
    await prisma.$disconnect();
  });
