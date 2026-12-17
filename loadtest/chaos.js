// k6 run for chaos experiments in production (week 15).
// Same workload and limits as steady.js (10 it/s, <= 50 VUs, 4 min, one test at a time),
// but WITHOUT "zero failures" thresholds: during the experiment errors are expected and
// are the evidence. Only the abort threshold stops the run.
//
//   k6 run -e BASE_URL=https://catatonics-prod.kubernetes.devops.cs.ut.ee \
//          --summary-export=chaos-summary.json loadtest/chaos.js
import {
    BASE_URL,
    commonOptions,
    setup,
    runWorkload,
} from './workload.js';

export { setup };

if (BASE_URL !== 'https://catatonics-prod.kubernetes.devops.cs.ut.ee') {
    throw new Error('Chaos experiments run in production only.');
}

export const options = {
    ...commonOptions,
    scenarios: {
        chaos: {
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
        // abort condition of the plan: more than 5 % server errors -> k6 stops the test
        server_errors: [{ threshold: 'rate<=0.05', abortOnFail: true, delayAbortEval: '20s' }],
        http_req_duration: ['p(95)<=500'],
        slow_requests: ['rate<=0.05'],
    },
    summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
};

export default function (data) {
    runWorkload(data);
}
