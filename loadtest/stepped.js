import {
    BASE_URL,
    commonOptions,
    sloThresholds,
    setup,
    runWorkload,
} from './workload.js';

export { setup };

if (BASE_URL !==
    'https://catatonics.kubernetes.devops.cs.ut.ee') {
    throw new Error('Stepped tests are allowed only in staging.');
}

const smoke = __ENV.SMOKE === 'true';

export const options = {
    ...commonOptions,

    scenarios: {
        stepped: {
            executor: 'ramping-arrival-rate',
            startRate: smoke ? 1 : 5,
            timeUnit: '1s',
            preAllocatedVUs: smoke ? 5 : 20,
            maxVUs: smoke ? 5 : 50,
            gracefulStop: '10s',

            stages: smoke
                ? [
                    { target: 2, duration: '5s' },
                    { target: 2, duration: '20s' },
                ]
                : [
                    { target: 10, duration: '5s' },
                    { target: 10, duration: '45s' },

                    { target: 20, duration: '5s' },
                    { target: 20, duration: '45s' },

                    { target: 30, duration: '5s' },
                    { target: 30, duration: '45s' },

                    { target: 40, duration: '5s' },
                    { target: 40, duration: '45s' },

                    { target: 50, duration: '5s' },
                    { target: 50, duration: '45s' },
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
