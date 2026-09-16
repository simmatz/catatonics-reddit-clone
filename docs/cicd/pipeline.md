# Pipeline

The pipeline was created through the addition of file .gitlab-ci.yml

## Stages

Hello

### Jobs

hello_world: executes "echo "Hello World!"

## Testing

Steps to test the pipeline

1. A new branch for testing was created from "main"
2. "This is a test edit" line was added to the README file
3. The change was commited to the new branch
4. A merge request was created from said branch to main
5. The branch was merged with main
6. The pipeline was triggered after the change (can be checked through build -> pipelines -> latest pipeline number -> see if logs have "Hello World!"
7. The hello_world job completed succesfully 
