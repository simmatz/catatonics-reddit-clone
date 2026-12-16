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
    throw new Error('The autoscaling test runs only in production.');
}

// KEDA scales reddit-api at 10 requests per second per replica. The workload sends about 90% of its
// requests to the API, so 25 iterations/s should give 3 replicas and 50 iterations/s 5 replicas.
// Each step is long because the metric lags 1-2 minutes and a new reddit-api Pod needs about a minute to start.
// Total 4m40s, within the course limits (50 req/s, 50 VUs, 5 minutes).
export const options = {
    ...commonOptions,

    scenarios: {
        autoscaling: {
            executor: 'ramping-arrival-rate',
            startRate: 5,
            timeUnit: '1s',
            preAllocatedVUs: 20,
            maxVUs: 50,
            gracefulStop: '10s',

            stages: [
                { target: 25, duration: '20s' },
                { target: 25, duration: '100s' },

                { target: 50, duration: '20s' },
                { target: 50, duration: '140s' },
            ],
        },
    },

    thresholds: sloThresholds,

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
