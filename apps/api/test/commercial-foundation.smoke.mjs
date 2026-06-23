import 'dotenv/config';
import { PrismaClient } from '@prisma/client';

const prisma = new PrismaClient();

const requiredTables = [
  'AuthSession',
  'Permission',
  'RoleDefinition',
  'RolePermission',
  'UserRoleAssignment',
  'FeatureFlag',
  'UserFeatureAssignment',
  'QuotaPlan',
  'QuotaPlanAssignment',
  'AdminMenu',
  'AssetObject',
  'SaveExportJob'
];

async function main() {
  const tableRows = await prisma.$queryRawUnsafe(`
    SELECT table_name
    FROM information_schema.tables
    WHERE table_schema = 'public'
      AND table_name = ANY(ARRAY[${requiredTables.map((table) => `'${table}'`).join(', ')}])
  `);

  const existingTables = new Set(tableRows.map((row) => row.table_name));
  const missingTables = requiredTables.filter((table) => !existingTables.has(table));

  if (missingTables.length > 0) {
    throw new Error(`Missing required tables: ${missingTables.join(', ')}`);
  }

  const seededUsers = await prisma.user.findMany({
    where: {
      email: {
        in: ['admin@example.com', 'tester@example.com', 'user@example.com']
      }
    },
    select: {
      email: true
    }
  });

  if (seededUsers.length !== 3) {
    throw new Error(`Expected 3 seeded users, found ${seededUsers.length}`);
  }

  console.log('Commercial foundation smoke test passed.');
}

main()
  .catch((error) => {
    console.error(error);
    process.exit(1);
  })
  .finally(async () => {
    await prisma.$disconnect();
  });
