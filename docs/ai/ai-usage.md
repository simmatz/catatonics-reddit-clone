# AI usage
## Phase 1
Because of tight schedules we decided to generate most of the code with AI, but we checked against the results with high criticism also we know how our system works and what happens inside.

## Phase 2
Since the feedback all over the course mentioned that AI usage is a bit over the top, we decided to cut down on simply generating code and more focused on general assistance. 
Some of us have used it as a kind of teacher or tutor guiding on how to do some of the dev and even ops tasks rather than just generating and validation.  

## Phase 3

AI (ChatGPT) was used to assist with creating and formatting PromQL queries for the Grafana monitoring dashboard. It helped with query syntax, selecting appropriate Prometheus functions, and explaining how the queries measure HTTP traffic, error rates, latency, CPU usage, and memory consumption.

AI was particularly useful for structuring complex queries and improving the clarity of the monitoring documentation. However, it did not always account for the application's actual metric names, labels, or histogram configuration. Therefore, the suggested queries needed to be checked against the metrics available in Grafana and adjusted where necessary.

Overall, AI was a helpful supporting tool, but verifying the queries and ensuring that the visualizations displayed meaningful results required manual work.

AI(Claude) was also used to figure out the way Configmaps and the kubernetes Secrets are working (generating an easy to understand explanation with examples) but application was manually.
