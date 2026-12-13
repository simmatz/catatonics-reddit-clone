import http from 'k6/http';
import { check } from 'k6';
import { Rate } from 'k6/metrics';

const STAGING_URL =
    'https://catatonics.kubernetes.devops.cs.ut.ee';

const PRODUCTION_URL =
    'https://catatonics-prod.kubernetes.devops.cs.ut.ee';

export const BASE_URL = (__ENV.BASE_URL || STAGING_URL)
    .replace(/\/+$/, '');

if (![STAGING_URL, PRODUCTION_URL].includes(BASE_URL)) {
    throw new Error('Only Catatonics hostnames are allowed.');
}

export const serverErrors = new Rate('server_errors');
export const slowRequests = new Rate('slow_requests');

export const commonOptions = {
    maxRedirects: 0,
    discardResponseBodies: true,
};

export const sloThresholds = {
    server_errors: ['rate<=0.001'],
    slow_requests: ['rate<=0.05'],
    http_req_failed: ['rate<=0.001'],
    http_req_duration: ['p(95)<=500'],
    dropped_iterations: ['count==0'],
};

http.setResponseCallback(http.expectedStatuses(200));

export function setup() {
    const response = http.get(
        `${BASE_URL}/api/v1/posts?limit=100`,
        {
            responseType: 'text',
            timeout: '10s',
            tags: { name: 'setup_feed' },
        }
    );

    if (response.status !== 200) {
        throw new Error(
            `Feed discovery failed: HTTP ${response.status}`
        );
    }

    const posts = response.json('posts')
        .filter(post => !post.isPrivate);

    if (posts.length === 0) {
        throw new Error('No public posts available for testing.');
    }

    return {
        postIds: posts.map(post => post.id),
        imagePostIds: posts
            .filter(post => post.hasImage)
            .map(post => post.id),
    };
}

function randomItem(items) {
    return items[Math.floor(Math.random() * items.length)];
}

export function runWorkload(data) {
    const choice = Math.random();
    const postId = randomItem(data.postIds);

    let path;
    let name;

    if (choice < 0.40) {
        path = '/api/v1/posts?limit=20';
        name = 'feed';
    } else if (choice < 0.65) {
        path = `/api/v1/posts/${postId}`;
        name = 'post_details';
    } else if (choice < 0.80) {
        path = `/api/v1/posts/${postId}/votes/count`;
        name = 'vote_count';
    } else if (choice < 0.90) {
        if (data.imagePostIds.length > 0) {
            const imagePostId = randomItem(data.imagePostIds);
            path = `/api/v1/posts/${imagePostId}/image`;
            name = 'post_image';
        } else {
            path = '/api/v1/posts?limit=20';
            name = 'feed';
        }
    } else {
        path = '/';
        name = 'frontend';
    }

    const response = http.get(`${BASE_URL}${path}`, {
        timeout: '10s',
        tags: { name },
    });

    serverErrors.add(
        response.status >= 500 && response.status < 600
    );

    slowRequests.add(response.timings.duration > 500);

    check(response, {
        'status is 200': r => r.status === 200,
    });
}
