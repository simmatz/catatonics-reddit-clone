import {
    BASE_URL,
    commonOptions,
    sloThresholds,
    setup,
    runWorkload,
} from './workload.js';

export { setup };

if (BASE_URL !==
    'https://catatonics-prod.kubernetes.devops.cs.ut.ee') {
    throw new Error('Deploy-under-load requires production.');
}

export const options = {
    ...commonOptions,

    scenarios: {
        steady: {
            executor: 'constant-arrival-rate',
            rate: 10,
            timeUnit: '1s',
            duration: '4m',
            preAllocatedVUs: 20,
            maxVUs: 50,
            gracefulStop: '10s',
        },
    },

    thresholds: {
        ...sloThresholds,
        http_req_failed: ['rate==0'],
        server_errors: ['rate==0'],
        checks: ['rate==1'],
    },

    summaryTrendStats: [
        'avg',
        'min',
        'med',
        'max',
        'p(90)',
        'p(95)',
        'p(99)',
    ],
};

export default function (data) {
    runWorkload(data);
}
