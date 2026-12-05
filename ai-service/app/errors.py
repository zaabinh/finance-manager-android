class AIError(Exception):
    def __init__(self, status: int, error: str, message: str):
        self.status, self.error, self.message = status, error, message


class ModelOutputError(ValueError):
    """Model output unparsable/invalid; retriable once by the pipeline."""
